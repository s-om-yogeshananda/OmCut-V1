package com.omcut.app.editor

import android.net.Uri
import com.omcut.app.utils.MediaInfo

enum class Tool(val label: String) {
    TRIM("Trim"), EFFECTS("Effects"), FILTER("Filter"), ANIMATION("Animation"),
    AUDIO("Audio"), OVERLAY("Overlay"), EXPORT("Export")
}

enum class AspectOption(val label: String, val ratio: Float?) {
    ORIGINAL("Original", null),
    R16_9("16:9", 16f / 9f),
    R9_16("9:16", 9f / 16f),
    R1_1("1:1", 1f),
    R4_5("4:5", 4f / 5f),
    R4_3("4:3", 4f / 3f),
    R21_9("21:9", 21f / 9f)
}

enum class ZoomMode(val label: String) { NONE("Off"), ZOOM_IN("Zoom in"), ZOOM_OUT("Zoom out") }

/** [shaderId] is the value the animation shader switches on. */
enum class AnimType(val label: String, val shaderId: Float) {
    SLIDE_UP("Slide up", 0f),
    FADE_IN("Fade in", 1f),
    FADE_OUT("Fade out", 2f),
    INK_DROP_IN("Ink drop in", 3f)
}

enum class AnimPlacement(val label: String) { START("At start"), END("At end") }

enum class ResolutionOption(val label: String, val shortSide: Int?) {
    P1080("1080p", 1080), P720("720p", 720), ORIGINAL("Original", null)
}

/** [mbps1080] is the H.264 bitrate for a 1080p / 30 fps video. */
enum class BitrateOption(val label: String, val mbps1080: Float) {
    LOW("Low", 4f), MEDIUM("Medium", 8f), HIGH("High", 12f), ULTRA("Ultra", 20f)
}

enum class CodecOption(val label: String) { H264("H.264"), H265("H.265 (HEVC)") }

data class EffectsState(
    val glowOn: Boolean = false,
    val glowIntensity: Float = 0.6f,
    val glitchOn: Boolean = false,
    val glitchIntensity: Float = 0.6f,
    val strobeOn: Boolean = false,
    val strobeIntensity: Float = 0.8f,
    val strobeSpeed: Float = 6f
)

data class FilterState(
    val hdrOn: Boolean = false,
    val strength: Float = 0.7f,
    val sharpness: Float = 0.8f
)

data class AnimationState(
    val enabled: Boolean = false,
    val type: AnimType = AnimType.FADE_IN,
    val placement: AnimPlacement = AnimPlacement.START,
    val durationSec: Float = 0.8f,
    /** Ink origin in UI coordinates (0,0 = top-left). */
    val inkX: Float = 0.5f,
    val inkY: Float = 0.5f
)

data class AudioState(
    val musicUri: Uri? = null,
    val musicName: String? = null,
    val musicDurationMs: Long = 0L,
    /** Where inside the music file playback starts. */
    val musicOffsetSec: Float = 0f,
    val musicVolume: Float = 1f,
    val originalVolume: Float = 1f
)

data class OverlayState(
    val uri: Uri,
    val isVideo: Boolean,
    val name: String,
    /** Overlay center, 0..1 across the frame (0,0 = top-left). */
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    /** Overlay width as a fraction of the frame width. */
    val scale: Float = 0.3f,
    val opacity: Float = 1f,
    val startSec: Float = 0f,
    val endSec: Float = 5f
)

data class ExportSettings(
    val resolution: ResolutionOption = ResolutionOption.P1080,
    val fps: Int = 30,
    val bitrate: BitrateOption = BitrateOption.HIGH,
    val codec: CodecOption = CodecOption.H264
)

data class Segment(val startMs: Long, val endMs: Long) {
    val durationMs: Long get() = endMs - startMs
}

/** Everything the user has configured. Immutable: the ViewModel replaces it on each change. */
data class ProjectState(
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    /** Cut points inside the trimmed range, in source milliseconds. */
    val splits: List<Long> = emptyList(),
    /** Start times of deleted parts (identifies a part by its start). */
    val removed: Set<Long> = emptySet(),
    val speed: Float = 1f,
    val rotation: Int = 0,
    val aspect: AspectOption = AspectOption.ORIGINAL,
    val zoomMode: ZoomMode = ZoomMode.NONE,
    val zoomAmount: Float = 1.5f,
    val effects: EffectsState = EffectsState(),
    val filter: FilterState = FilterState(),
    val animation: AnimationState = AnimationState(),
    val audio: AudioState = AudioState(),
    val overlay: OverlayState? = null,
    val export: ExportSettings = ExportSettings()
) {
    /** The kept parts of the source, in order. */
    fun segments(): List<Segment> {
        if (trimEndMs <= trimStartMs) return emptyList()
        val cuts = splits.filter { it > trimStartMs && it < trimEndMs }.distinct().sorted()
        val bounds = listOf(trimStartMs) + cuts + listOf(trimEndMs)
        return bounds.zipWithNext()
            .filter { (a, b) -> b > a && a !in removed }
            .map { (a, b) -> Segment(a, b) }
    }

    fun sourceDurationMs(): Long = segments().sumOf { it.durationMs }

    /** Duration of the exported video (after speed change). */
    fun outputDurationMs(): Long = (sourceDurationMs() / speed).toLong()

    /** Changing any of these requires rebuilding the preview effect chain. */
    fun previewKey(): PreviewKey = PreviewKey(
        rotation, aspect, zoomMode,
        effects.glowOn, effects.glitchOn, effects.strobeOn, filter.hdrOn,
        animation.enabled, animation.type, overlay?.uri, overlay?.isVideo ?: false
    )
}

data class PreviewKey(
    val rotation: Int,
    val aspect: AspectOption,
    val zoom: ZoomMode,
    val glow: Boolean,
    val glitch: Boolean,
    val strobe: Boolean,
    val hdr: Boolean,
    val animOn: Boolean,
    val animType: AnimType,
    val overlayUri: Uri?,
    val overlayIsVideo: Boolean
)

data class SourceState(val uri: Uri, val name: String, val info: MediaInfo)

sealed interface ExportUi {
    data object Idle : ExportUi
    data class Running(val progress: Int, val label: String) : ExportUi
    data class Done(val uri: Uri, val mime: String, val message: String) : ExportUi
    data class Failed(val message: String) : ExportUi
}
