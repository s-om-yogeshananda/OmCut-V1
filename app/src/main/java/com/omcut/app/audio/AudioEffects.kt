package com.omcut.app.audio

import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import com.omcut.app.editor.AudioState
import kotlin.math.abs
import kotlin.math.min

/** Audio processors for the export: speed, volume and the background music track. */
object AudioEffects {

    /** Gain control. Returns null when the volume is (almost) 100%. */
    fun volumeProcessor(volume: Float): ChannelMixingAudioProcessor? {
        if (abs(volume - 1f) < 0.01f) return null
        val processor = ChannelMixingAudioProcessor()
        // One matrix per possible input channel count (mono, stereo, 5.1).
        for (channels in intArrayOf(1, 2, 6)) {
            processor.putChannelMixingMatrix(ChannelMixingMatrix.create(channels, channels).scaleBy(volume))
        }
        return processor
    }

    /** Time-stretches audio so it stays in sync with the sped-up / slowed-down video. */
    fun speedProcessor(speed: Float): SonicAudioProcessor? {
        if (abs(speed - 1f) < 0.001f) return null
        val sonic = SonicAudioProcessor()
        sonic.setSpeed(speed)
        return sonic
    }

    fun forOriginal(speed: Float, volume: Float): List<AudioProcessor> =
        listOfNotNull<AudioProcessor>(speedProcessor(speed), volumeProcessor(volume))

    /**
     * Background music as an audio-only item. It starts [AudioState.musicOffsetSec] seconds into the
     * file and is cut to the length of the video so it never makes the export longer.
     */
    fun musicItem(audio: AudioState, outputDurationMs: Long): EditedMediaItem? {
        val uri = audio.musicUri ?: return null
        val offsetMs = (audio.musicOffsetSec * 1000f).toLong()
        if (audio.musicDurationMs <= offsetMs + 100L) return null
        val endMs = min(audio.musicDurationMs, offsetMs + outputDurationMs)
        val item = MediaItem.Builder()
            .setUri(uri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(offsetMs)
                    .setEndPositionMs(endMs)
                    .build()
            )
            .build()
        val processors = listOfNotNull<AudioProcessor>(volumeProcessor(audio.musicVolume))
        return EditedMediaItem.Builder(item)
            .setRemoveVideo(true)
            .setEffects(Effects(processors, emptyList()))
            .build()
    }
}
