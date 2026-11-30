package com.omcut.app.effects

import android.content.Context
import androidx.media3.common.Effect
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.TextureOverlay
import com.google.common.collect.ImmutableList
import com.omcut.app.editor.ProjectState
import com.omcut.app.editor.ZoomMode
import com.omcut.app.export.OutputSize

/**
 * Builds the video effect chain. The same code builds the live preview chain (small [target] size)
 * and the export chain (full size), so what you see is what you export.
 *
 * Order: frame drop -> rotate -> crop to aspect -> zoom -> resize -> effects -> HDR -> animation -> overlay.
 * Heavy shaders run after the resize so they work on as few pixels as possible.
 */
object EffectChain {

    fun build(
        context: Context,
        project: ProjectState,
        params: ShaderParams,
        target: OutputSize,
        liveVideoOverlay: Boolean,
        maxFrameRate: Int?
    ): List<Effect> {
        val chain = mutableListOf<Effect>()

        // 30 fps export: drop frames above 30 fps (a 30 fps source is untouched).
        if (maxFrameRate != null && maxFrameRate <= 30) {
            chain += FrameDropEffect.createDefaultFrameDropEffect(30f)
        }

        if (project.rotation % 360 != 0) {
            chain += ScaleAndRotateTransformation.Builder()
                .setRotationDegrees(project.rotation.toFloat())
                .build()
        }

        project.aspect.ratio?.let { ratio ->
            chain += Presentation.createForAspectRatio(ratio, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)
        }

        if (project.zoomMode != ZoomMode.NONE) {
            chain += ZoomTransformation(params, project.zoomMode)
        }

        chain += Presentation.createForWidthAndHeight(target.width, target.height, Presentation.LAYOUT_SCALE_TO_FIT)

        if (project.effects.glowOn) chain += GlowEffect(params)
        if (project.effects.glitchOn) chain += GlitchEffect(params)
        if (project.effects.strobeOn) chain += StrobeEffect(params)
        if (project.filter.hdrOn) chain += HdrEffect(params)

        if (project.animation.enabled) chain += AnimationEffect(params, project.animation.type)

        project.overlay?.let { overlay ->
            val textureOverlay = MediaOverlay(
                context = context,
                uri = overlay.uri,
                isVideo = overlay.isVideo,
                params = params,
                frameWidthPx = target.width,
                liveVideo = liveVideoOverlay
            )
            chain += OverlayEffect(ImmutableList.of<TextureOverlay>(textureOverlay))
        }
        return chain
    }
}
