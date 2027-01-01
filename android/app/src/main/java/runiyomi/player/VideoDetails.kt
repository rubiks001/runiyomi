package runiyomi.player

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import androidx.media3.common.MimeTypes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.File

/** What there is to know about a video file. What's unknown is null or 0. */
data class VideoDetails(
    val name: String?,
    val size: Long = 0,
    val modified: Long = 0,
    /** Where it is, as a file manager shows it. Empty for the phone's storage itself. */
    val folder: String? = null,
    val seconds: Long = 0,
    val width: Int = 0,
    val height: Int = 0,
    val type: String? = null,
) {
    companion object {

        /** Asks the file itself, so that it's right even if the list is older. */
        suspend fun read(context: Context, uri: Uri): VideoDetails = withContext(Dispatchers.IO) {
            try {
                when (uri.scheme) {
                    ContentResolver.SCHEME_CONTENT -> readDocument(context, uri)
                    else -> File(uri.path.orEmpty()).let {
                        VideoDetails(it.name, it.length(), it.lastModified(), folderOf(it.path))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "No details of $uri" }
                VideoDetails(null)
            }
        }

        private fun readDocument(context: Context, uri: Uri): VideoDetails {
            val isDocument = DocumentsContract.isDocumentUri(context, uri)
            val columns = listOfNotNull(
                OpenableColumns.DISPLAY_NAME,
                OpenableColumns.SIZE,
                Document.COLUMN_LAST_MODIFIED.takeIf { isDocument },
            )
            val folder = if (isDocument) folderOf(DocumentsContract.getDocumentId(uri)) else null
            return context.contentResolver.query(uri, columns.toTypedArray(), null, null, null)
                ?.use { cursor ->
                    if (!cursor.moveToFirst()) return@use null
                    VideoDetails(
                        name = cursor.getString(0),
                        size = cursor.getLong(1),
                        modified = if (isDocument) cursor.getLong(2) else 0,
                        folder = folder,
                    )
                }
                ?: VideoDetails(null, folder = folder)
        }
    }
}

/**
 * The folder a file is in, without what Android puts in front of it.
 *
 * @param path the file's path, or the id Android gives it, such as "primary:Movies/Film.mp4".
 * @return null if it can't be told.
 */
internal fun folderOf(path: String): String? {
    val readable = path.removePrefix("raw:")
    if (readable.startsWith('/')) {
        val inStorage = Regex("^/storage/(?:emulated/\\d+|self/primary)/(.*)$").find(readable)?.groupValues?.get(1)
        return (inStorage ?: readable.removePrefix("/storage/")).substringBeforeLast('/', "")
    }
    val volume = readable.substringBefore(':', "")
    val rest = readable.substringAfter(':')
    return when {
        volume.isEmpty() -> null
        volume == "primary" -> rest.substringBeforeLast('/', "")
        // An SD card, which is called something like 1A2B-3C4D
        Regex("[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}").matches(volume) -> "$volume/$rest".substringBeforeLast('/')
        else -> null
    }
}

/** @return for example "MP4 · H.264". */
internal fun describeType(fileName: String?, mimeType: String?): String? {
    val container = fileName?.substringAfterLast('.', "")?.takeIf { it.length in 2..4 }?.uppercase()
    val codec = when (mimeType) {
        null -> null
        MimeTypes.VIDEO_H264 -> "H.264"
        MimeTypes.VIDEO_H265 -> "H.265"
        MimeTypes.VIDEO_AV1 -> "AV1"
        MimeTypes.VIDEO_VP8 -> "VP8"
        MimeTypes.VIDEO_VP9 -> "VP9"
        MimeTypes.VIDEO_MP4V -> "MPEG-4"
        MimeTypes.VIDEO_MPEG2 -> "MPEG-2"
        MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision"
        else -> mimeType.substringAfter('/').removePrefix("x-").uppercase()
    }
    return listOfNotNull(container, codec).joinToString(" · ").ifEmpty { null }
}
