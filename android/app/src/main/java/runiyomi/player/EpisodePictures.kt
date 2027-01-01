package runiyomi.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.source.local.image.VideoFrame
import tachiyomi.source.local.io.LocalSourceFileSystem
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest

/** @param image null if the phone can't show one of this video. */
@Immutable
class EpisodePicture(val image: ImageBitmap?, val seconds: Long)

/**
 * Small pictures to recognize the videos in a list by. Taking one out of a video takes a moment, so it's done for a few
 * at a time, only for those on the screen, and once for every video.
 */
@Inject
@SingleIn(AppScope::class)
class EpisodePictures(
    private val context: Context,
    private val fileSystem: LocalSourceFileSystem,
) {

    private val folder by lazy { File(context.cacheDir, "episode_pictures").also { it.mkdirs() } }
    private val recent = LruCache<String, EpisodePicture>(MAX_RECENT)
    private val files = Dispatchers.IO.limitedParallelism(4)
    private val videos = Dispatchers.IO.limitedParallelism(2)

    /** The one that is still in memory, so that it is there at once when scrolling back. */
    fun recent(chapter: Chapter): EpisodePicture? = recent.get(key(chapter))

    suspend fun get(chapter: Chapter): EpisodePicture {
        val key = key(chapter)
        recent.get(key)?.let { return it }
        val saved = File(folder, key)
        val picture = withContext(files) { read(saved) } ?: withContext(videos) {
            // Scrolled past while it waited for others
            ensureActive()
            val uri = fileSystem.getChapterFile(chapter.url)?.uri ?: return@withContext EpisodePicture(null, 0)
            val frame = VideoFrame.read(context, uri, SIZE)
            save(saved, frame)
            EpisodePicture(frame.image?.asImageBitmap(), frame.seconds)
        }
        recent.put(key, picture)
        return picture
    }

    /** Another video with the same name has another date. */
    private fun key(chapter: Chapter) = MessageDigest.getInstance("SHA-256")
        .digest("${chapter.url} ${chapter.dateUpload}".toByteArray())
        .take(16)
        .joinToString("") { "%02x".format(it) }

    private fun read(file: File): EpisodePicture? {
        if (!file.exists()) return null
        return try {
            DataInputStream(file.inputStream().buffered()).use { input ->
                val seconds = input.readLong()
                val bytes = input.readBytes()
                // It may have failed for another reason than the video
                if (bytes.isEmpty() && System.currentTimeMillis() - file.lastModified() > RETRY_AFTER) return null
                val image = if (bytes.isEmpty()) null else BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
                EpisodePicture(image?.asImageBitmap(), seconds)
            }
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e)
            null
        }
    }

    private fun save(file: File, frame: VideoFrame) {
        try {
            val new = File(folder, "${file.name}.new")
            DataOutputStream(new.outputStream().buffered()).use { output ->
                output.writeLong(frame.seconds)
                frame.image?.compress(Bitmap.CompressFormat.JPEG, 80, output)
            }
            new.renameTo(file)
            removeOldest()
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e)
        }
    }

    private fun removeOldest() {
        val all = folder.listFiles().orEmpty()
        if (all.size <= MAX_SAVED) return
        all.sortedBy { it.lastModified() }.take(all.size - MAX_SAVED * 9 / 10).forEach { it.delete() }
    }

    private companion object {
        const val SIZE = 384
        const val MAX_RECENT = 60
        const val MAX_SAVED = 2000
        const val RETRY_AFTER = 24 * 60 * 60 * 1000L
    }
}
