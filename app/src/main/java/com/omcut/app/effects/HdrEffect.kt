package com.omcut.app.effects

import android.content.Context
import androidx.media3.common.util.GlProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram

/** Dark cinematic HDR look: local contrast, deep shadows, boosted saturation and heavy sharpening. */
class HdrEffect(private val params: ShaderParams) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        HdrShader(useHdr, params)
}

private class HdrShader(useHdr: Boolean, private val params: ShaderParams) :
    SinglePassShader(useHdr, FRAGMENT) {

    override fun setUniforms(program: GlProgram, presentationTimeUs: Long) {
        program.setFloatsUniform("uTexelSize", floatArrayOf(1f / frameWidth, 1f / frameHeight))
        program.setFloatUniform("uStrength", params.hdrStrength)
        program.setFloatUniform("uSharp", params.sharpness)
    }

    companion object {
        private const val FRAGMENT = """
precision highp float;
uniform sampler2D uTexSampler;
uniform vec2 uTexelSize;   // 1/width, 1/height
uniform float uStrength;   // HDR strength 0..1
uniform float uSharp;      // sharpness 0..1
varying vec2 vUv;

vec3 tex(vec2 uv) { return texture2D(uTexSampler, uv).rgb; }
float luma(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }

void main() {
  vec2 t = uTexelSize;
  vec3 c = tex(vUv);

  // 1) Unsharp mask: subtract a 3x3 Gaussian blur from the pixel and add the difference back.
  vec3 blur = c * 4.0
      + (tex(vUv + vec2(t.x, 0.0)) + tex(vUv - vec2(t.x, 0.0))
       + tex(vUv + vec2(0.0, t.y)) + tex(vUv - vec2(0.0, t.y))) * 2.0
      + tex(vUv + t) + tex(vUv - t)
      + tex(vUv + vec2(t.x, -t.y)) + tex(vUv + vec2(-t.x, t.y));
  blur /= 16.0;
  vec3 sharp = c + (c - blur) * (uSharp * 3.0);

  // 2) Local contrast: compare with a wide 8-tap neighbourhood (about 0.8% of frame height).
  //    t.x / t.y = height / width, which keeps the sampling ring circular.
  float r = 0.008;
  vec2 o = vec2(r * (t.x / t.y), r);
  vec3 wide = (tex(vUv + vec2(o.x, 0.0)) + tex(vUv - vec2(o.x, 0.0))
             + tex(vUv + vec2(0.0, o.y)) + tex(vUv - vec2(0.0, o.y))
             + tex(vUv + o) + tex(vUv - o)
             + tex(vUv + vec2(o.x, -o.y)) + tex(vUv + vec2(-o.x, o.y))) / 8.0;
  vec3 x = clamp(sharp + (sharp - wide) * (uStrength * 1.1), 0.0, 1.0);

  // 3) Tone: S-curve for punch, then darken the shadows and add gamma for a deep, moody look.
  vec3 s = x * x * (3.0 - 2.0 * x);
  x = mix(x, s, uStrength * 0.85);
  float l = luma(x);
  x *= mix(1.0, 0.72 + 0.28 * smoothstep(0.0, 0.6, l), uStrength);
  x = pow(x, vec3(1.0 + 0.25 * uStrength));

  // 4) Saturation boost around the luma.
  float l2 = luma(x);
  x = mix(vec3(l2), x, 1.0 + 0.7 * uStrength);

  // 5) Subtle cinematic grade: cool shadows, warm highlights.
  vec3 shadowTint = vec3(-0.02, 0.0, 0.03);
  vec3 highTint = vec3(0.03, 0.015, -0.02);
  x += uStrength * mix(shadowTint, highTint, smoothstep(0.2, 0.8, l2));

  gl_FragColor = vec4(clamp(x, 0.0, 1.0), 1.0);
}
"""
    }
}
