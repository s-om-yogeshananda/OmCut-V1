package com.omcut.app.editor

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.omcut.app.audio.AudioExtractor
import com.omcut.app.effects.EffectChain
import com.omcut.app.effects.ShaderParams
import com.omcut.app.export.ExportManager
import com.omcut.app.export.ExportOutcome
import com.omcut.app.export.ExportPlanner
import com.omcut.app.utils.MediaProbe
import com.omcut.app.utils.PermissionHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Holds the project, the preview player and the export pipeline. All methods run on the main thread. */
class OmCutViewModel(application: Application) : AndroidViewModel(application) {

    private val ctx: Context = application.applicationContext

    /** Preview player. Frames pass through the same effect chain as the export, at low resolution. */
    val player: ExoPlayer = ExoPlayer.Builder(ctx).build()
    private val musicPlayer: ExoPlayer = ExoPlayer.Builder(ctx).build()

    /** Live shader values read by the GL thread on every preview frame. */
    private val liveParams = ShaderParams()
    private val exportManager = ExportManager(ctx)
    private val audioExtractor = AudioExtractor(ctx)

    private val _project = MutableStateFlow(ProjectState())
    val project: StateFlow<ProjectState> = _project.asStateFlow()

    private val _source = MutableStateFlow<SourceState?>(null)
    val source: StateFlow<SourceState?> = _source.asStateFlow()

    private val _tool = MutableStateFlow(Tool.TRIM)
    val tool: StateFlow<Tool> = _tool.asStateFlow()

    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position.asStateFlow()

    private val _playing = MutableStateFlow(false)
    val playing: StateFlow<Boolean> = _playing.asStateFlow()

    private val _exportUi = MutableStateFlow<ExportUi>(ExportUi.Idle)
    val exportUi: StateFlow<ExportUi> = _exportUi.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _permissionRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val permissionRequests: SharedFlow<Unit> = _permissionRequests.asSharedFlow()

    /** Parts currently loaded into the player (same order as the playlist). */
    private var loadedSegments: List<Segment> = emptyList()

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _playing.value = isPlaying
                syncMusic()
            }

            override fun onPlayerError(error: PlaybackException) {
                toast("Playback error: ${error.errorCodeName}")
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                syncMusic()
            }
        })
        musicPlayer.repeatMode = Player.REPEAT_MODE_OFF

        // Light-weight position polling for the seek bar and music drift correction.
        viewModelScope.launch {
            while (isActive) {
                _position.value = globalPositionMs()
                correctMusicDrift()
                delay(100)
            }
        }
    }

    fun toast(message: String) {
        _messages.tryEmit(message)
    }

    fun selectTool(tool: Tool) {
        _tool.value = tool
    }

    // ---------------------------------------------------------------- project updates

    fun update(transform: (ProjectState) -> ProjectState) {
        val old = _project.value
        val new = transform(old)
        if (new == old) return
        _project.value = new
        onProjectChanged(old, new)
    }

    private fun onProjectChanged(old: ProjectState, new: ProjectState) {
        val src = _source.value ?: return
        syncParams(new)

        val cutsChanged = old.trimStartMs != new.trimStartMs || old.trimEndMs != new.trimEndMs ||
            old.splits != new.splits || old.removed != new.removed
        if (cutsChanged) {
            val sourcePos = currentSourcePositionMs()
            rebuildPlaylist(sourceToGlobal(new.segments(), sourcePos))
        }
        if (old.previewKey() != new.previewKey()) applyPreviewEffects(src)
        if (old.speed != new.speed) player.setPlaybackSpeed(new.speed)

        player.volume = new.audio.originalVolume.coerceIn(0f, 1f)
        musicPlayer.volume = new.audio.musicVolume.coerceIn(0f, 1f)
        if (old.audio.musicUri != new.audio.musicUri) prepareMusic(new.audio.musicUri)
        if (old.audio.musicOffsetSec != new.audio.musicOffsetSec) syncMusic()
    }

    private fun syncParams(p: ProjectState) {
        liveParams.load(p, p.outputDurationMs() * 1000L)
    }

    // ---------------------------------------------------------------- picking media

    fun onVideoPicked(uri: Uri) {
        viewModelScope.launch {
            val (info, name) = withContext(Dispatchers.IO) {
                MediaProbe.probeVideo(ctx, uri) to MediaProbe.displayName(ctx, uri)
            }
            if (info == null) {
                toast("Could not read this video")
                return@launch
            }
            player.pause()
            val keepExport = _project.value.export
            val fresh = ProjectState(trimEndMs = info.durationMs, export = keepExport)
            _project.value = fresh
            _source.value = SourceState(uri, name, info)
            _exportUi.value = ExportUi.Idle
            syncParams(fresh)
            prepareMusic(null)
            applyPreviewEffects(_source.value!!)
            rebuildPlaylist(0L)
            player.setPlaybackSpeed(1f)
            player.volume = 1f
        }
    }

    fun onMusicPicked(uri: Uri) {
        viewModelScope.launch {
            val (duration, name) = withContext(Dispatchers.IO) {
                MediaProbe.durationMs(ctx, uri) to MediaProbe.displayName(ctx, uri)
            }
            if (duration <= 0L) {
                toast("Could not read this audio file")
                return@launch
            }
            update {
                it.copy(
                    audio = it.audio.copy(
                        musicUri = uri,
                        musicName = name,
                        musicDurationMs = duration,
                        musicOffsetSec = 0f
                    )
                )
            }
        }
    }

    fun removeMusic() {
        update { it.copy(audio = it.audio.copy(musicUri = null, musicName = null, musicDurationMs = 0L, musicOffsetSec = 0f)) }
    }

    fun onOverlayPicked(uri: Uri) {
        viewModelScope.launch {
            val (mime, name) = withContext(Dispatchers.IO) {
                (ctx.contentResolver.getType(uri) ?: "") to MediaProbe.displayName(ctx, uri)
            }
            val endSec = (_project.value.outputDurationMs() / 1000f).coerceAtLeast(1f)
            update {
                it.copy(overlay = OverlayState(uri = uri, isVideo = mime.startsWith("video"), name = name, endSec = endSec))
            }
        }
    }

    fun removeOverlay() {
        update { it.copy(overlay = null) }
    }

    // ---------------------------------------------------------------- trim / split

    fun setTrim(startMs: Long, endMs: Long) {
        val total = _source.value?.info?.durationMs ?: return
        var s = startMs.coerceIn(0L, total)
        var e = endMs.coerceIn(0L, total)
        if (e - s < MIN_PART_MS) {
            if (s + MIN_PART_MS <= total) e = s + MIN_PART_MS else s = (e - MIN_PART_MS).coerceAtLeast(0L)
        }
        update { it.copy(trimStartMs = s, trimEndMs = e) }
    }

    fun splitAtPlayhead() {
        val p = _project.value
        val at = currentSourcePositionMs()
        val inside = p.segments().firstOrNull { at > it.startMs + MIN_PART_MS && at < it.endMs - MIN_PART_MS }
        if (inside == null) {
            toast("Move the playhead away from the edges of a part to split")
            return
        }
        update { it.copy(splits = it.splits + at) }
    }

    fun deletePartAtPlayhead() {
        val p = _project.value
        val segments = p.segments()
        if (segments.size <= 1) {
            toast("You need at least one part")
            return
        }
        val idx = player.currentMediaItemIndex.coerceIn(0, loadedSegments.lastIndex.coerceAtLeast(0))
        val part = loadedSegments.getOrNull(idx) ?: return
        update { it.copy(removed = it.removed + part.startMs) }
    }

    fun resetCuts() {
        val total = _source.value?.info?.durationMs ?: return
        update { it.copy(trimStartMs = 0L, trimEndMs = total, splits = emptyList(), removed = emptySet()) }
    }

    // ---------------------------------------------------------------- playback

    fun togglePlay() {
        if (_source.value == null) return
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) seekToGlobal(0L)
            player.play()
        }
    }

    fun pausePlayback() {
        player.pause()
        musicPlayer.pause()
    }

    fun seekToFraction(fraction: Float) {
        val total = loadedSegments.sumOf { it.durationMs }
        seekToGlobal((total * fraction.coerceIn(0f, 1f)).toLong())
    }

    private fun seekToGlobal(ms: Long) {
        if (loadedSegments.isEmpty()) return
        val (index, pos) = locate(loadedSegments, ms)
        player.seekTo(index, pos)
        _position.value = ms
        syncMusic()
    }

    private fun globalPositionMs(): Long {
        if (loadedSegments.isEmpty()) return 0L
        val idx = player.currentMediaItemIndex.coerceIn(0, loadedSegments.lastIndex)
        val before = loadedSegments.take(idx).sumOf { it.durationMs }
        return before + player.currentPosition.coerceAtLeast(0L)
    }

    private fun currentSourcePositionMs(): Long {
        if (loadedSegments.isEmpty()) return 0L
        val idx = player.currentMediaItemIndex.coerceIn(0, loadedSegments.lastIndex)
        return loadedSegments[idx].startMs + player.currentPosition.coerceAtLeast(0L)
    }

    private fun sourceToGlobal(segments: List<Segment>, sourceMs: Long): Long {
        var acc = 0L
        for (s in segments) {
            if (sourceMs < s.startMs) return acc
            if (sourceMs <= s.endMs) return acc + (sourceMs - s.startMs)
            acc += s.durationMs
        }
        return (acc - 1L).coerceAtLeast(0L)
    }

    private fun locate(segments: List<Segment>, globalMs: Long): Pair<Int, Long> {
        var remaining = globalMs.coerceAtLeast(0L)
        segments.forEachIndexed { i, s ->
            if (remaining < s.durationMs || i == segments.lastIndex) {
                return i to remaining.coerceAtMost(s.durationMs)
            }
            remaining -= s.durationMs
        }
        return 0 to 0L
    }

    private fun rebuildPlaylist(globalMs: Long) {
        val src = _source.value ?: return
        val segments = _project.value.segments()
        loadedSegments = segments
        if (segments.isEmpty()) {
            player.clearMediaItems()
            return
        }
        val items = segments.map { s ->
            MediaItem.Builder()
                .setUri(src.uri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(s.startMs)
                        .setEndPositionMs(s.endMs)
                        .build()
                )
                .build()
        }
        val (index, pos) = locate(segments, globalMs)
        player.setMediaItems(items, index, pos)
        player.prepare()
    }

    private fun applyPreviewEffects(src: SourceState) {
        try {
            val p = _project.value
            val size = ExportPlanner.fitSize(src.info, p.rotation, p.aspect, ExportPlanner.PREVIEW_SHORT_SIDE)
            val effects = EffectChain.build(ctx, p, liveParams, size, liveVideoOverlay = false, maxFrameRate = null)
            player.setVideoEffects(effects)
        } catch (e: Exception) {
            toast("Preview effect error: ${e.message}")
        }
    }

    // ---------------------------------------------------------------- music preview

    private fun prepareMusic(uri: Uri?) {
        musicPlayer.stop()
        musicPlayer.clearMediaItems()
        if (uri != null) {
            musicPlayer.setMediaItem(MediaItem.fromUri(uri))
            musicPlayer.prepare()
            syncMusic()
        }
    }

    private fun expectedMusicPositionMs(): Long {
        val p = _project.value
        val outputPos = (globalPositionMs() / p.speed).toLong()
        return (p.audio.musicOffsetSec * 1000f).toLong() + outputPos
    }

    private fun syncMusic() {
        if (_project.value.audio.musicUri == null) return
        musicPlayer.seekTo(expectedMusicPositionMs())
        if (player.isPlaying) musicPlayer.play() else musicPlayer.pause()
    }

    private fun correctMusicDrift() {
        if (_project.value.audio.musicUri == null || !player.isPlaying) return
        val expected = expectedMusicPositionMs()
        if (abs(musicPlayer.currentPosition - expected) > 600L) musicPlayer.seekTo(expected)
    }

    // ---------------------------------------------------------------- export

    fun startExport() {
        val src = _source.value
        if (src == null) {
            toast("Pick a video first")
            return
        }
        if (_exportUi.value is ExportUi.Running) return
        if (_project.value.segments().isEmpty()) {
            toast("Nothing to export")
            return
        }
        if (!PermissionHelper.canWriteMedia(ctx)) {
            _permissionRequests.tryEmit(Unit)
            toast("Allow storage access, then tap Export again.")
            return
        }
        pausePlayback()
        _exportUi.value = ExportUi.Running(0, "Exporting video")
        exportManager.exportVideo(
            scope = viewModelScope,
            project = _project.value,
            source = src,
            onProgress = { _exportUi.value = ExportUi.Running(it, "Exporting video") },
            onOutcome = { handleOutcome(it, "video/mp4", "Saved to Movies/OMCut") }
        )
    }

    fun extractAudioFromCurrent() {
        val src = _source.value
        if (src == null) toast("Pick a video first") else extractAudioFrom(src.uri)
    }

    fun extractAudioFrom(uri: Uri) {
        if (_exportUi.value is ExportUi.Running) return
        if (!PermissionHelper.canWriteMedia(ctx)) {
            _permissionRequests.tryEmit(Unit)
            toast("Allow storage access, then try again.")
            return
        }
        viewModelScope.launch {
            val hasAudio = withContext(Dispatchers.IO) { MediaProbe.hasAudio(ctx, uri) }
            if (!hasAudio) {
                toast("This video has no audio track")
                return@launch
            }
            _exportUi.value = ExportUi.Running(0, "Extracting audio")
            audioExtractor.extract(
                scope = viewModelScope,
                uri = uri,
                onProgress = { _exportUi.value = ExportUi.Running(it, "Extracting audio") },
                onOutcome = { handleOutcome(it, "audio/mp4", "Saved to Music/OMCut") }
            )
        }
    }

    fun cancelOperation() {
        exportManager.cancel()
        audioExtractor.cancel()
        _exportUi.value = ExportUi.Idle
        toast("Cancelled")
    }

    fun dismissExportResult() {
        if (_exportUi.value !is ExportUi.Running) _exportUi.value = ExportUi.Idle
    }

    private fun handleOutcome(outcome: ExportOutcome, mime: String, message: String) {
        _exportUi.value = when (outcome) {
            is ExportOutcome.Success -> ExportUi.Done(outcome.uri, mime, message)
            is ExportOutcome.Failure -> ExportUi.Failed(outcome.message)
            ExportOutcome.Cancelled -> ExportUi.Idle
        }
    }

    override fun onCleared() {
        exportManager.cancel()
        audioExtractor.cancel()
        player.release()
        musicPlayer.release()
        super.onCleared()
    }

    private companion object {
        const val MIN_PART_MS = 300L
    }
}
