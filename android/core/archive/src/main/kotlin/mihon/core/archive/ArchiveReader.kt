package mihon.core.archive

import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import me.zhanghai.android.libarchive.ArchiveException
import java.io.Closeable
import java.io.FilterInputStream
import java.io.InputStream

class ArchiveReader(pfd: ParcelFileDescriptor) : Closeable {
    private val size = pfd.statSize
    private val address = Os.mmap(0, size, OsConstants.PROT_READ, OsConstants.MAP_PRIVATE, pfd.fileDescriptor, 0)

    fun <T> useEntries(block: (Sequence<ArchiveEntry>) -> T): T = ArchiveInputStream(address, size).use {
        block(generateSequence { it.getNextEntry() })
    }

    /**
     * Goes through all files once, which is much faster than asking for one after the other.
     *
     * @param onFile gets a stream that only works until it returns.
     */
    fun forEachFile(onFile: (ArchiveEntry, InputStream) -> Unit) {
        ArchiveInputStream(address, size).use { archive ->
            val content = object : FilterInputStream(archive) {
                // The archive is still needed for the next file
                override fun close() = Unit
            }
            while (true) {
                val entry = archive.getNextEntry() ?: break
                if (entry.isFile) onFile(entry, content)
            }
        }
    }

    fun getInputStream(entryName: String): InputStream? {
        val archive = ArchiveInputStream(address, size)
        try {
            while (true) {
                val entry = archive.getNextEntry() ?: break
                if (entry.name == entryName) {
                    return archive
                }
            }
        } catch (e: ArchiveException) {
            archive.close()
            throw e
        }
        archive.close()
        return null
    }

    override fun close() {
        Os.munmap(address, size)
    }
}
