package com.omcut.app.effects

import android.graphics.Matrix
import androidx.media3.effect.MatrixTransformation
import com.omcut.app.editor.ZoomMode

/**
 * Scale animation over the whole clip: slowly zooms in (1x -> amount) or out (amount -> 1x).
 * Implemented as a time-based matrix, so it costs almost nothing on the GPU.
 */
class ZoomTransformation(
    private val params: ShaderParams,
    private val mode: ZoomMode
) : MatrixTransformation {

    override fun getMatrix(presentationTimeUs: Long): Matrix {
        val total = params.totalDurationUs.coerceAtLeast(1L).toFloat()
        val progress = (presentationTimeUs / total).coerceIn(0f, 1f)
        // Smoothstep easing so the zoom starts and ends gently.
        val eased = progress * progress * (3f - 2f * progress)
        val amount = params.zoomAmount.coerceAtLeast(1f)
        val scale = when (mode) {
            ZoomMode.ZOOM_IN -> 1f + (amount - 1f) * eased
            ZoomMode.ZOOM_OUT -> amount - (amount - 1f) * eased
            ZoomMode.NONE -> 1f
        }
        return Matrix().apply { setScale(scale, scale) }
    }
}
