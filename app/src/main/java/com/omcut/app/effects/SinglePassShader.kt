package com.omcut.app.effects

import android.opengl.GLES20
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.effect.BaseGlShaderProgram

/**
 * Vertex shader shared by all effects: draws a full-screen quad and derives the
 * texture coordinate (vUv, 0..1) from the clip-space position.
 */
internal const val VERTEX_SHADER = """
attribute vec4 aFramePosition;
varying vec2 vUv;
void main() {
  gl_Position = aFramePosition;
  vUv = aFramePosition.xy * 0.5 + 0.5;
}
"""

private fun createProgram(fragmentSource: String): GlProgram {
    try {
        val program = GlProgram(VERTEX_SHADER, fragmentSource)
        program.setBufferAttribute(
            "aFramePosition",
            GlUtil.getNormalizedCoordinateBounds(),
            GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
        )
        return program
    } catch (e: GlUtil.GlException) {
        throw VideoFrameProcessingException(e)
    }
}

/**
 * Base class for effects that run one fragment shader over each frame.
 * Subclasses provide the fragment shader source and set their own uniforms.
 * The input texture is always bound to the sampler "uTexSampler".
 */
abstract class SinglePassShader(useHdr: Boolean, fragmentSource: String) :
    BaseGlShaderProgram(useHdr, /* texturePoolCapacity= */ 1) {

    private val program: GlProgram = createProgram(fragmentSource)

    protected var frameWidth: Int = 1
    protected var frameHeight: Int = 1

    /** Set effect-specific uniforms. Every uniform set here must be used by the fragment shader. */
    protected abstract fun setUniforms(program: GlProgram, presentationTimeUs: Long)

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        frameWidth = inputWidth
        frameHeight = inputHeight
        return Size(inputWidth, inputHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            program.use()
            program.setSamplerTexIdUniform("uTexSampler", inputTexId, /* texUnitIndex= */ 0)
            setUniforms(program, presentationTimeUs)
            program.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, /* first= */ 0, /* count= */ 4)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }

    override fun release() {
        super.release()
        try {
            program.delete()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }
}
