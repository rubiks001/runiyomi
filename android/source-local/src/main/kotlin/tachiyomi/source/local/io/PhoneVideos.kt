package tachiyomi.source.local.io

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import dev.zacsweers.metro.Inject
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat

/** The videos on the phone, as Android keeps a list of them. Only with the permission to read videos. */
@Inject
class PhoneVideos(private val context: Context) {

    fun isAllowed(): Boolean {
        return ContextCompat.checkSelfPermission(context, PERMISSION) == PackageManager.PERMISSION_GRANTED
    }

    /** The paths of all folders that have videos. */
    fun findFolders(): Set<String> {
        if (!isAllowed()) return emptySet()
        return try {
            @Suppress("DEPRECATION")
            val column = MediaStore.Video.Media.DATA
            context.contentResolver
                .query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, arrayOf(column), null, null, null)
                ?.use { cursor ->
                    buildSet { while (cursor.moveToNext()) cursor.getString(0)?.let { add(it.substringBeforeLast('/')) } }
                }
                .orEmpty()
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Android can't list the videos" }
            emptySet()
        }
    }

    companion object {
        val PERMISSION = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }
}
