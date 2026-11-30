package com.omcut.app.effects

import android.content.Context
import androidx.media3.common.util.GlProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram

/** Terror strobe: flashes between normal, high-contrast dark and red-tinted frames. */
class StrobeEffect(private val params: ShaderParams) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        StrobeShader(useHdr, params)
}

private class StrobeShader(useHdr: Boolean, private val params: ShaderParams) :
    SinglePassShader(useHdr, FRAGMENT) {

    override fun setUniforms(program: GlProgram, presentationTimeUs: Long) {
        program.setFloatUniform("uTime", presentationTimeUs / 1_000_000f)
        program.setFloatUniform("uIntensity", params.strobe)
        program.setFloatUniform("uSpeed", params.strobeHz)
    }

    companion object {
        private const val FRAGMENT = """
precision highp float;
uniform sampler2D uTexSampler;
uniform float uTime;       // seconds
uniform float uIntensity;  // 0..1, how strongly the flash states replace the original
uniform float uSpeed;      // state changes per second (flash speed)
varying vec2 vUv;

float luma(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }

void main() {
  vec4 c = texture2D(uTexSampler, vUv);

  // Three states cycle: 0 = normal, 1 = dark high-contrast, 2 = red tint.
  float state = mod(floor(uTime * uSpeed), 3.0);

  vec3 outColor = c.rgb;
  if (state > 0.5 && state < 1.5) {
    // Dark, crushed, high-contrast look.
    vec3 d = clamp((c.rgb - 0.5) * 2.0 + 0.5, 0.0, 1.0);
    outColor = pow(d, vec3(1.9)) * 0.55;
  } else if (state >= 1.5) {
    // Red-tinted look: keep brightness detail, push everything into red.
    float l = luma(c.rgb);
    l = clamp((l - 0.5) * 1.6 + 0.5, 0.0, 1.0);
    outColor = vec3(l * 1.4 + 0.12, l * 0.16, l * 0.10);
  }

  gl_FragColor = vec4(mix(c.rgb, outColor, uIntensity), c.a);
}
"""
    }
}
