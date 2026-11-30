package com.omcut.app.effects

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlaySettings
import kotlin.math.roundToInt

/**
 * Image or video overlay drawn on top of the main video.
 *
 * - Images (including PNG with transparency) are decoded once and scaled to the requested width.
 * - Videos are sampled frame by frame with MediaMetadataRetriever (10 fps) when [liveVideo] is true
 *   (export); in the preview only the first frame is shown to keep the player light.
 *
 * Position, scale, opacity and the start/end window are read live from [params].
 * [frameWidthPx] is the pixel width of the frame the overlay is drawn on, which lets the scale be
 * expressed as a fraction of the video width at any resolution.
 */
class MediaOverlay(
    private val context: Context,
    private val uri: Uri,
    private val isVideo: Boolean,
    private val params: ShaderParams,
    private val frameWidthPx: Int,
    private val liveVideo: Boolean
) : BitmapOverlay() {

    private val transparent: Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    private var prepared = false
    private var source: Bitmap? = null
    private var retriever: MediaMetadataRetriever? = null
    private var videoDurationUs = 0L

    private var cached: Bitmap? = null
    private var cachedWidth = -1
    private var cachedBucket = Long.MIN_VALUE

    private fun prepare() {
        if (prepared) return
        prepared = true
        try {
            if (isVideo) {
                val r = MediaMetadataRetriever()
                r.setDataSource(context, uri)
                retriever = r
                videoDurationUs = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L) * 1000L
                source = r.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } else {
                source = decodeImage()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not load overlay: ${e.message}")
        }
    }

    /** Decodes the image no larger than needed (keeps memory low). Alpha is preserved. */
    private fun decodeImage(): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= frameWidthPx.coerceAtLeast(64)) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }

    private fun isVisible(presentationTimeUs: Long): Boolean =
        presentationTimeUs >= params.ovStartUs && presentationTimeUs <= params.ovEndUs

    private fun scaleTo(src: Bitmap, targetWidth: Int): Bitmap {
        val targetHeight = (targetWidth.toFloat() * src.height / src.width).roundToInt().coerceAtLeast(2)
        return Bitmap.createScaledBitmap(src, targetWidth, targetHeight, true)
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        prepare()
        val src = source ?: return transparent
        if (!isVisible(presentationTimeUs)) return transparent

        val targetWidth = (frameWidthPx * params.ovScale).roundToInt().coerceAtLeast(2)

        if (isVideo && liveVideo && retriever != null) {
            // 10 frames per second, looped if the overlay clip is shorter than its time window.
            var local = (presentationTimeUs - params.ovStartUs).coerceAtLeast(0L)
            if (videoDurationUs > 0) local %= videoDurationUs
            val bucket = local / 100_000L
            if (bucket != cachedBucket || targetWidth != cachedWidth || cached == null) {
                try {
                    val frame = retriever?.getFrameAtTime(bucket * 100_000L, MediaMetadataRetriever.OPTION_CLOSEST)
                    cached = scaleTo(frame ?: src, targetWidth)
                } catch (e: Exception) {
                    Log.w(TAG, "Overlay frame failed: ${e.message}")
                    cached = scaleTo(src, targetWidth)
                }
                cachedBucket = bucket
                cachedWidth = targetWidth
            }
            return cached ?: transparent
        }

        if (targetWidth != cachedWidth || cached == null) {
            cached = scaleTo(src, targetWidth)
            cachedWidth = targetWidth
        }
        return cached ?: transparent
    }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        val alpha = if (isVisible(presentationTimeUs)) params.ovOpacity else 0f
        return OverlaySettings.Builder()
            // Anchor the centre of the overlay ...
            .setOverlayFrameAnchor(0f, 0f)
            // ... at the chosen point of the video (NDC: x right, y up).
            .setBackgroundFrameAnchor(params.ovX * 2f - 1f, 1f - params.ovY * 2f)
            .setAlphaScale(alpha)
            .build()
    }

    override fun release() {
        try {
            retriever?.release()
        } catch (ignored: Exception) {
        }
        retriever = null
        super.release()
    }

    private companion object {
        const val TAG = "OMCutOverlay"
    }
}
