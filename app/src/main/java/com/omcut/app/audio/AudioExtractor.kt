package com.omcut.app.audio

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.omcut.app.export.ExportOutcome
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

/**
 * Extracts the audio track of any video as AAC in an .m4a file and saves it to Music/OMCut.
 * If the source audio is already AAC it is copied without re-encoding (lossless, instant).
 * Must be called on the main thread.
 */
class AudioExtractor(private val context: Context) {

    private var transformer: Transformer? = null
    private var progressJob: Job? = null
    private var tempFile: File? = null
    private var cancelled = false

    fun extract(
        scope: CoroutineScope,
        uri: Uri,
        onProgress: (Int) -> Unit,
        onOutcome: (ExportOutcome) -> Unit
    ) {
        cancelled = false
        val dir = File(context.cacheDir, "export").apply { mkdirs() }
        val output = File(dir, "OMCut_audio_${timestamp()}.m4a")
        tempFile = output

        val listener = object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                progressJob?.cancel()
                if (cancelled) return
                scope.launch(Dispatchers.IO) {
                    try {
                        val saved = MediaStoreSaver.saveAudio(context, output, output.name)
                        output.delete()
                        withContext(Dispatchers.Main) { onOutcome(ExportOutcome.Success(saved)) }
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) {
                            onOutcome(ExportOutcome.Failure("Could not save the audio: ${e.message}"))
                        }
                    }
                }
            }

            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                progressJob?.cancel()
                output.delete()
                if (cancelled) return
                onOutcome(ExportOutcome.Failure("Audio extraction failed (code ${exportException.errorCode}): ${exportException.message}"))
            }
        }

        try {
            val item = EditedMediaItem.Builder(MediaItem.fromUri(uri)).setRemoveVideo(true).build()
            val t = Transformer.Builder(context)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(listener)
                .build()
            transformer = t
            t.start(item, output.absolutePath)
            progressJob = scope.launch {
                val holder = ProgressHolder()
                while (isActive) {
                    if (t.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress)
                    delay(250)
                }
            }
        } catch (e: Exception) {
            output.delete()
            onOutcome(ExportOutcome.Failure("Could not start audio extraction: ${e.message}"))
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
}
