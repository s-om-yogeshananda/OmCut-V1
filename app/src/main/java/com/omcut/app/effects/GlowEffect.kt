package com.omcut.app.effects

import android.content.Context
import androidx.media3.common.util.GlProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram

/** Bright-area bloom: blurred bright pixels are added back on top of the frame. */
class GlowEffect(private val params: ShaderParams) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        GlowShader(useHdr, params)
}

private class GlowShader(useHdr: Boolean, private val params: ShaderParams) :
    SinglePassShader(useHdr, FRAGMENT) {

    override fun setUniforms(program: GlProgram, presentationTimeUs: Long) {
        program.setFloatsUniform("uTexelSize", floatArrayOf(1f / frameWidth, 1f / frameHeight))
        program.setFloatUniform("uIntensity", params.glow)
    }

    companion object {
        private const val FRAGMENT = """
precision highp float;
uniform sampler2D uTexSampler;
uniform vec2 uTexelSize;   // 1/width, 1/height
uniform float uIntensity;  // 0..1
varying vec2 vUv;

float luma(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }

void main() {
  vec4 base = texture2D(uTexSampler, vUv);

  // Blur radius as a fraction of frame height; aspectFix keeps the blur circular.
  float radius = 0.02 + 0.04 * uIntensity;
  vec2 aspectFix = vec2(uTexelSize.x / uTexelSize.y, 1.0);

  // Single-pass blur: 20 taps on a golden-angle spiral approximate a wide Gaussian.
  // Only the bright part of each tap (soft threshold on luma) contributes, so only
  // highlights bleed light into their surroundings.
  vec3 bloom = vec3(0.0);
  float total = 0.0;
  for (int i = 0; i < 20; i++) {
    float fi = float(i);
    float angle = fi * 2.39996323;            // golden angle in radians
    float rad = sqrt((fi + 0.5) / 20.0);      // even coverage of the disc
    vec2 off = vec2(cos(angle), sin(angle)) * rad * radius * aspectFix;
    vec3 s = texture2D(uTexSampler, vUv + off).rgb;
    float bright = smoothstep(0.55, 0.95, luma(s));
    float w = 1.0 - 0.6 * rad;                // centre taps count more
    bloom += s * bright * w;
    total += w;
  }
  bloom /= total;

  // Additive blend; intensity 0 leaves the frame untouched.
  vec3 result = base.rgb + bloom * (2.4 * uIntensity);
  gl_FragColor = vec4(result, base.a);
}
"""
    }
}
