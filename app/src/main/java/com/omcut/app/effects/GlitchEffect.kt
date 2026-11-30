package com.omcut.app.effects

import android.content.Context
import androidx.media3.common.util.GlProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram

/** Shaky glitch: random shake, RGB channel split and horizontal slice displacement, driven by time. */
class GlitchEffect(private val params: ShaderParams) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        GlitchShader(useHdr, params)
}

private class GlitchShader(useHdr: Boolean, private val params: ShaderParams) :
    SinglePassShader(useHdr, FRAGMENT) {

    override fun setUniforms(program: GlProgram, presentationTimeUs: Long) {
        program.setFloatUniform("uTime", presentationTimeUs / 1_000_000f)
        program.setFloatUniform("uIntensity", params.glitch)
    }

    companion object {
        private const val FRAGMENT = """
precision highp float;
uniform sampler2D uTexSampler;
uniform float uTime;       // seconds
uniform float uIntensity;  // 0..1
varying vec2 vUv;

float hash(float n) { return fract(sin(n * 127.1) * 43758.5453); }
float hash2(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }

void main() {
  // The glitch "ticks" 24 times per second so every tick looks like a new random frame.
  float t = floor(uTime * 24.0);

  // Random gating: higher intensity means glitch bursts happen more often.
  float burst = step(0.55 - 0.3 * uIntensity, hash(t * 1.7));

  // 1) Whole-frame shake in a random direction.
  vec2 shake = (vec2(hash(t + 1.0), hash(t + 2.0)) - 0.5) * 0.04 * uIntensity * burst;
  vec2 uv = vUv + shake;

  // 2) Horizontal slice displacement: the frame is cut into 24 bands and some bands slide sideways.
  float band = floor(uv.y * 24.0);
  float bandRand = hash2(vec2(band, t));
  float slice = step(0.82 - 0.25 * uIntensity, bandRand) * burst;
  uv.x += (hash2(vec2(band, t + 9.0)) - 0.5) * 0.25 * uIntensity * slice;
  uv = clamp(uv, 0.0, 1.0);

  // 3) RGB channel split: red and blue are sampled at opposite horizontal offsets.
  float split = (0.004 + 0.02 * burst) * uIntensity;
  float r = texture2D(uTexSampler, vec2(uv.x + split, uv.y)).r;
  vec4 g = texture2D(uTexSampler, uv);
  float b = texture2D(uTexSampler, vec2(uv.x - split, uv.y)).b;

  gl_FragColor = vec4(r, g.g, b, g.a);
}
"""
    }
}
