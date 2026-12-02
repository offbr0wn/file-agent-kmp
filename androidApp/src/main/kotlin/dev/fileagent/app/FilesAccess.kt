package dev.fileagent.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment

/**
 * Can the app read and move files across shared storage?
 * Android 11+: "All files access" (MANAGE_EXTERNAL_STORAGE).
 * Android 10: the old storage permission, with requestLegacyExternalStorage in the manifest
 * so java.io paths keep working there.
 */
fun hasFilesAccess(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= 30) {
        Environment.isExternalStorageManager()
    } else {
        context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

/** The runtime permissions Android 10 asks for. Empty on Android 11+. */
val legacyStoragePermissions: Array<String> =
    if (Build.VERSION.SDK_INT >= 30) {
        emptyArray()
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }
