package com.omcut.app.utils

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/** Runtime permission logic for Android 6 - 14. */
object PermissionHelper {

    /** Permissions worth requesting for reading media, depending on the OS version. */
    fun mediaPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_AUDIO,
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_AUDIO,
            Manifest.permission.READ_MEDIA_IMAGES
        )
        Build.VERSION.SDK_INT >= 29 -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        else -> arrayOf(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
    }

    private fun granted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    /** Permissions from [mediaPermissions] that are not granted yet. */
    fun missing(context: Context): Array<String> =
        mediaPermissions().filter { !granted(context, it) }.toTypedArray()

    /** Android 10+ saves through MediaStore without any permission; Android 9- needs WRITE_EXTERNAL_STORAGE. */
    fun canWriteMedia(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 29 || granted(context, Manifest.permission.WRITE_EXTERNAL_STORAGE)

    fun writePermission(): Array<String> = arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE)
}
