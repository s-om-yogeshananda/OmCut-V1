package com.omcut.app.export

import com.omcut.app.editor.AspectOption
import com.omcut.app.editor.CodecOption
import com.omcut.app.editor.ExportSettings
import com.omcut.app.utils.MediaInfo
import kotlin.math.min
import kotlin.math.roundToInt

data class OutputSize(val width: Int, val height: Int)

/** Computes output resolution and bitrate. Shared by the preview (small size) and the export. */
object ExportPlanner {

    /** Preview frames are processed at this short-side size to keep the GPU load low while editing. */
    const val PREVIEW_SHORT_SIDE = 540

    /**
     * Final frame size after rotation and aspect-ratio crop, limited to [targetShortSide]
     * (never upscaled). 1080p therefore means 1920x1080 for landscape and 1080x1920 for portrait.
     */
    fun fitSize(info: MediaInfo, userRotation: Int, aspect: AspectOption, targetShortSide: Int?): OutputSize {
        var w = info.displayWidth
        var h = info.displayHeight
        if (userRotation % 180 != 0) {
            val tmp = w
            w = h
            h = tmp
        }
        aspect.ratio?.let { ratio ->
            if (w.toFloat() / h > ratio) {
                w = (h * ratio).roundToInt()
            } else {
                h = (w / ratio).roundToInt()
            }
        }
        val scale = if (targetShortSide == null) 1.0 else min(1.0, targetShortSide.toDouble() / min(w, h))
        return OutputSize(even(w * scale), even(h * scale))
    }

    private fun even(v: Double): Int {
        val r = v.roundToInt().coerceAtLeast(2)
        return if (r % 2 == 0) r else r + 1
    }

    /** Target video bitrate in bits per second. */
    fun bitrate(size: OutputSize, settings: ExportSettings): Int {
        val pixelRatio = (size.width.toDouble() * size.height) / (1920.0 * 1080.0)
        var bps = settings.bitrate.mbps1080 * 1_000_000.0 * pixelRatio
        if (settings.fps >= 60) bps *= 1.5
        if (settings.codec == CodecOption.H265) bps *= 0.7
        return bps.coerceIn(1_000_000.0, 80_000_000.0).toInt()
    }
}
