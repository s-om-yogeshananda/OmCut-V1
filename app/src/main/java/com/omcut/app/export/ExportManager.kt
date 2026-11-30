package com.omcut.app.export

import android.content.Context
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.omcut.app.audio.AudioEffects
import com.omcut.app.editor.CodecOption
import com.omcut.app.editor.ProjectState
import com.omcut.app.editor.SourceState
import com.omcut.app.effects.EffectChain
import com.omcut.app.effects.ShaderParams
import com.omcut.app.utils.MediaStoreSaver
import com.omcut.app.utils.timestamp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

/**
 * Exports the project with Media3 Transformer (hardware MediaCodec encoders).
 * Must be called on the main thread (Transformer requires an application looper).
 * The result is written to the cache first, then copied to Movies/OMCut through MediaStore.
 */
class ExportManager(private val context: Context) {

    private var transformer: Transformer? = null
    private var progressJob: Job? = null
    private var tempFile: File? = null
    private var cancelled = false

    fun exportVideo(
        scope: CoroutineScope,
        project: ProjectState,
        source: SourceState,
        onProgress: (Int) -> Unit,
        onOutcome: (ExportOutcome) -> Unit
    ) {
        cancelled = false
        val size = ExportPlanner.fitSize(source.info, project.rotation, project.aspect, project.export.resolution.shortSide)

        val prepared: Pair<Composition, File> = try {
            val dir = File(context.cacheDir, "export").apply { mkdirs() }
            Pair(buildComposition(project, source, size), File(dir, "OMCut_${timestamp()}.mp4"))
        } catch (e: Exception) {
            onOutcome(ExportOutcome.Failure("Could not prepare export: ${e.message}"))
            return
        }
        val composition = prepared.first
        val output = prepared.second
        tempFile = output

        val bitrate = ExportPlanner.bitrate(size, project.export)
        val encoderFactory = DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build())
            .setEnableFallback(true)
            .build()
        val mime = if (project.export.codec == CodecOption.H265) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264

        val listener = object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                progressJob?.cancel()
                if (cancelled) return
                scope.launch(Dispatchers.IO) {
                    try {
                        val uri = MediaStoreSaver.saveVideo(context, output, output.name)
                        output.delete()
                        withContext(Dispatchers.Main) { onOutcome(ExportOutcome.Success(uri)) }
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) {
                            onOutcome(ExportOutcome.Failure("Could not save the video: ${e.message}"))
                        }
                    }
                }
            }

            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                progressJob?.cancel()
                output.delete()
                if (cancelled) return
                onOutcome(ExportOutcome.Failure("Export failed (code ${exportException.errorCode}): ${exportException.message}"))
            }
        }

        try {
            val t = Transformer.Builder(context)
                .setVideoMimeType(mime)
                .setEncoderFactory(encoderFactory)
                .addListener(listener)
                .build()
            transformer = t
            t.start(composition, output.absolutePath)
            progressJob = scope.launch {
                val holder = ProgressHolder()
                while (isActive) {
                    if (t.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress)
                    delay(250)
                }
            }
        } catch (e: Exception) {
            output.delete()
            onOutcome(ExportOutcome.Failure("Could not start export: ${e.message}"))
        }
    }

    fun cancel() {
        cancelled = true
        progressJob?.cancel()
        try {
            transformer?.cancel()
        } catch (ignored: Exception) {
        }
        tempFile?.delete()
    }

    private fun buildComposition(project: ProjectState, source: SourceState, size: OutputSize): Composition {
        val segments = project.segments()
        require(segments.isNotEmpty()) { "Nothing to export" }
        val speed = project.speed
        val outputDurationUs = (segments.sumOf { it.durationMs } * 1000L / speed).toLong()

        // Parameters are fixed for the export (a private copy, independent of the live preview values).
        val params = ShaderParams().apply { load(project, outputDurationUs) }
        val videoEffects = EffectChain.build(
            context = context,
            project = project,
            params = params,
            target = size,
            liveVideoOverlay = true,
            maxFrameRate = project.export.fps
        )

        val muteOriginal = project.audio.originalVolume <= 0.001f
        val items = segments.map { segment ->
            val mediaItem = MediaItem.Builder()
                .setUri(source.uri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(segment.startMs)
                        .setEndPositionMs(segment.endMs)
                        .build()
                )
                .build()
            // Speed is applied per item; everything else runs on the finished composition.
            val itemVideo: List<Effect> =
                if (abs(speed - 1f) > 0.001f) listOf(SpeedChangeEffect(speed)) else emptyList()
            EditedMediaItem.Builder(mediaItem)
                .setRemoveAudio(muteOriginal)
                .setEffects(Effects(AudioEffects.forOriginal(speed, project.audio.originalVolume), itemVideo))
                .build()
        }

        val videoSequence = EditedMediaItemSequence(items)
        val music = AudioEffects.musicItem(project.audio, outputDurationUs / 1000L)
        val builder = if (music != null) {
            Composition.Builder(videoSequence, EditedMediaItemSequence(listOf(music)))
        } else {
            Composition.Builder(videoSequence)
        }
        return builder.setEffects(Effects(emptyList(), videoEffects)).build()
    }
}
