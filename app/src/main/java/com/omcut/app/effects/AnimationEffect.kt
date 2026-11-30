package com.omcut.app.effects

import android.content.Context
import androidx.media3.common.util.GlProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.omcut.app.editor.AnimType

/**
 * Entry / exit animation: slide up, fade in, fade out or an organic ink-drop reveal.
 * At the clip start the animation plays over the first N seconds, at the clip end over the last N seconds.
 */
class AnimationEffect(private val params: ShaderParams, private val type: AnimType) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        AnimationShader(useHdr, params, type)
}

private class AnimationShader(
    useHdr: Boolean,
    private val params: ShaderParams,
    private val type: AnimType
) : SinglePassShader(useHdr, FRAGMENT) {

    override fun setUniforms(program: GlProgram, presentationTimeUs: Long) {
        val duration = params.animDurationUs.coerceAtLeast(1L).toFloat()
        val atStart = params.animAtStart
        // "Visibility progress": 0 = fully hidden, 1 = fully shown.
        val raw = if (atStart) {
            presentationTimeUs / duration
        } else {
            (params.totalDurationUs - presentationTimeUs) / duration
        }
        program.setFloatUniform("uV", raw.coerceIn(0f, 1f))
        program.setFloatUniform("uType", type.shaderId)
        program.setFloatUniform("uEnd", if (atStart) 0f else 1f)
        program.setFloatUniform("uAspect", frameWidth.toFloat() / frameHeight.toFloat())
        program.setFloatsUniform("uCenter", floatArrayOf(params.inkX, params.inkY))
    }

    companion object {
        private const val FRAGMENT = """
precision highp float;
uniform sampler2D uTexSampler;
uniform float uV;        // visibility progress 0..1
uniform float uType;     // 0 slide up, 1 fade in, 2 fade out, 3 ink drop in
uniform float uEnd;      // 1 when the animation plays at the end of the clip
uniform float uAspect;   // width / height
uniform vec2 uCenter;    // ink origin (0..1, GL coordinates)
varying vec2 vUv;

// ---- value noise + fractal brownian motion (organic ink edge) ----
float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123); }

float noise(vec2 p) {
  vec2 i = floor(p);
  vec2 f = fract(p);
  vec2 u = f * f * (3.0 - 2.0 * f);
  return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), u.x),
             mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), u.x), u.y);
}

float fbm(vec2 p) {
  float v = 0.0;
  float a = 0.5;
  for (int i = 0; i < 4; i++) {
    v += a * noise(p);
    p = p * 2.03 + vec2(17.0, 9.0);
    a *= 0.5;
  }
  return v;
}

void main() {
  vec3 outColor = vec3(0.0);

  if (uType < 0.5) {
    // SLIDE UP: the frame moves up from the bottom (start) or leaves upwards (end), ease-out cubic.
    float e = 1.0 - pow(1.0 - uV, 3.0);
    float s = 1.0 - e;
    float sy = mix(vUv.y + s, vUv.y - s, uEnd);
    if (sy >= 0.0 && sy <= 1.0) {
      outColor = texture2D(uTexSampler, vec2(vUv.x, sy)).rgb;
    }
  } else if (uType < 2.5) {
    // FADE IN / FADE OUT: blend with black according to the visibility progress.
    outColor = texture2D(uTexSampler, vUv).rgb * uV;
  } else {
    // INK DROP IN: the frame appears inside an expanding blob whose edge is distorted by noise.
    vec3 base = texture2D(uTexSampler, vUv).rgb;
    vec2 p = (vUv - uCenter) * vec2(uAspect, 1.0);
    float d = length(p);

    // Furthest distance from the origin to any corner, so the blob always covers the frame at uV = 1.
    vec2 farCorner = vec2(max(uCenter.x, 1.0 - uCenter.x) * uAspect, max(uCenter.y, 1.0 - uCenter.y));
    float maxR = length(farCorner);

    float e = 1.0 - pow(1.0 - uV, 2.0);                      // fast start, slow finish
    float wobble = 0.55 * smoothstep(0.0, 0.25, e);           // no distortion while the drop is a point
    float n = fbm(vUv * vec2(uAspect, 1.0) * 3.5 + 7.0);      // large organic shape
    float n2 = fbm(p * 8.0 - e * 2.0);                        // small animated tendrils
    float edgeDist = d + (n - 0.47) * wobble + (n2 - 0.47) * 0.12 * smoothstep(0.0, 0.25, e);

    float r = mix(-0.05, maxR + 0.45, e);                     // blob radius
    float m = 1.0 - smoothstep(r - 0.025, r + 0.025, edgeDist);

    // Dark ink rim just inside the edge of the blob.
    float rim = smoothstep(r - 0.10, r, edgeDist) * m;
    outColor = base * (1.0 - 0.55 * rim) * m;
  }

  gl_FragColor = vec4(outColor, 1.0);
}
"""
    }
}
