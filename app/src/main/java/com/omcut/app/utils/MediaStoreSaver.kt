package com.omcut.app.utils

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException

/** Copies finished files into the public Movies/OMCut or Music/OMCut folders through MediaStore. */
object MediaStoreSaver {

    fun saveVideo(context: Context, source: File, displayName: String): Uri =
        save(context, source, displayName, "video/mp4", isVideo = true)

    fun saveAudio(context: Context, source: File, displayName: String): Uri =
        save(context, source, displayName, "audio/mp4", isVideo = false)

    private fun save(context: Context, source: File, displayName: String, mime: String, isVideo: Boolean): Uri {
        val resolver = context.contentResolver
        val folder = if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_MUSIC

        if (Build.VERSION.SDK_INT >= 29) {
            val collection = if (isVideo) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/OMCut")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values) ?: throw IOException("Could not create MediaStore entry")
            try {
                val out = resolver.openOutputStream(uri) ?: throw IOException("Could not open output stream")
                out.use { stream -> source.inputStream().use { input -> input.copyTo(stream) } }
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
                return uri
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        }

        // Android 9 and older: write into the public folder, then register it with MediaStore.
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(folder), "OMCut")
        if (!dir.exists() && !dir.mkdirs()) throw IOException("Could not create ${dir.absolutePath}")
        val dest = File(dir, displayName)
        source.copyTo(dest, overwrite = true)
        val values = ContentValues().apply {
            @Suppress("DEPRECATION")
            put(MediaStore.MediaColumns.DATA, dest.absolutePath)
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            if (!isVideo) put(MediaStore.Audio.Media.IS_MUSIC, 1)
        }
        val table = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        return resolver.insert(table, values) ?: Uri.fromFile(dest)
    }
}
