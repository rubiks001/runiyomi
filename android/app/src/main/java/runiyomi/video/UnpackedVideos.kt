package runiyomi.video

import android.content.Context
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Videos from inside an archive, which can only be played once they are files of their own.
 * They are unpacked when they come on screen, and deleted when the chapter is closed.
 */
class UnpackedVideos(parent: File) {

    private val directory = File(parent, "chapter-${System.nanoTime()}")
    private var isClosed = false

    @Synchronized
    fun get(index: Int, open: () -> InputStream): File {
        if (isClosed) throw IOException("The chapter is closed")
        val file = File(directory, index.toString())
        if (file.exists()) return file
        clean(directory.parentFile!!, olderThan = System.currentTimeMillis() - DAY_MILLIS)
        directory.mkdirs()
        // Under another name until it's complete, so half a video is never taken for a whole one
        val partial = File(directory, "$index.part")
        try {
            open().use { input -> partial.outputStream().use { input.copyTo(it) } }
            if (!partial.renameTo(file)) throw IOException("Can't unpack the video")
        } finally {
            partial.delete()
        }
        return file
    }

    @Synchronized
    fun close() {
        isClosed = true
        directory.deleteRecursively()
    }

    internal companion object {
        private const val DAY_MILLIS = 24 * 60 * 60 * 1000L

        /** Removes what is left from when the app was closed while reading. */
        fun clean(parent: File, olderThan: Long) {
            parent.listFiles().orEmpty().filter { it.lastModified() < olderThan }.forEach { it.deleteRecursively() }
        }
    }
}

val Context.videoCacheDir: File get() = File(cacheDir, "reader-videos")
