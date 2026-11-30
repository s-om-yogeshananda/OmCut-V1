package com.omcut.app.effects

import com.omcut.app.editor.AnimPlacement
import com.omcut.app.editor.ProjectState

/**
 * Live, thread-safe parameter box shared between the UI thread and the GL thread.
 * Shader programs read these fields on every frame, so sliders update the preview instantly
 * without rebuilding the effect chain.
 */
class ShaderParams {
    @Volatile var glow = 0.6f
    @Volatile var glitch = 0.6f
    @Volatile var strobe = 0.8f
    @Volatile var strobeHz = 6f
    @Volatile var hdrStrength = 0.7f
    @Volatile var sharpness = 0.8f

    @Volatile var animAtStart = true
    @Volatile var animDurationUs = 800_000L
    @Volatile var inkX = 0.5f
    @Volatile var inkY = 0.5f

    /** Length of the output timeline in microseconds (after speed change). */
    @Volatile var totalDurationUs = 1_000_000L
    @Volatile var zoomAmount = 1.5f

    @Volatile var ovX = 0.5f
    @Volatile var ovY = 0.5f
    @Volatile var ovScale = 0.3f
    @Volatile var ovOpacity = 1f
    @Volatile var ovStartUs = 0L
    @Volatile var ovEndUs = 0L

    fun load(p: ProjectState, outputDurationUs: Long) {
        glow = p.effects.glowIntensity
        glitch = p.effects.glitchIntensity
        strobe = p.effects.strobeIntensity
        strobeHz = p.effects.strobeSpeed
        hdrStrength = p.filter.strength
        sharpness = p.filter.sharpness

        animAtStart = p.animation.placement == AnimPlacement.START
        animDurationUs = (p.animation.durationSec * 1_000_000f).toLong()
        inkX = p.animation.inkX
        // UI y grows downwards, GL y grows upwards.
        inkY = 1f - p.animation.inkY

        totalDurationUs = outputDurationUs.coerceAtLeast(1L)
        zoomAmount = p.zoomAmount

        p.overlay?.let {
            ovX = it.x
            ovY = it.y
            ovScale = it.scale
            ovOpacity = it.opacity
            ovStartUs = (it.startSec * 1_000_000f).toLong()
            ovEndUs = (it.endSec * 1_000_000f).toLong()
        }
    }
}
