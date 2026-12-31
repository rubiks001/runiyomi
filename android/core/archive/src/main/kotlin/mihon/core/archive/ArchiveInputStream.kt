package mihon.core.archive

import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import me.zhanghai.android.libarchive.ArchiveException
import java.io.InputStream
import java.nio.ByteBuffer
import kotlin.concurrent.Volatile
import mihon.core.archive.ArchiveEntry as MihonArchiveEntry

internal class ArchiveInputStream(buffer: Long, size: Long) : InputStream() {
    private val lock = Any()

    @Volatile
    private var isClosed = false

    private val archive = Archive.readNew()

    init {
        try {
            Archive.setCharset(archive, Charsets.UTF_8.name().toByteArray())
            Archive.readSupportFilterAll(archive)
            Archive.readSupportFormatAll(archive)
            Archive.readOpenMemoryUnsafe(archive, buffer, size)
        } catch (e: ArchiveException) {
            close()
            throw e
        }
    }

    private val oneByteBuffer = ByteBuffer.allocateDirect(1)

    override fun read(): Int {
        oneByteBuffer.clear()
        return if (read(oneByteBuffer) > 0) oneByteBuffer.get(0).toUByte().toInt() else -1
    }

    // Never more than asked for, or decoders that ask for a few bytes get their memory overwritten
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        val count = read(ByteBuffer.wrap(b, off, len))
        return if (count > 0) count else -1
    }

    /** Fills the buffer from its position up to its limit. */
    private fun read(buffer: ByteBuffer): Int {
        val start = buffer.position()
        Archive.readData(archive, buffer)
        return buffer.position() - start
    }

    override fun close() {
        synchronized(lock) {
            if (isClosed) return
            isClosed = true
        }

        Archive.readFree(archive)
    }

    fun getNextEntry(): MihonArchiveEntry? {
        return Archive.readNextHeader(archive).takeUnless { it == 0L }?.let { entry ->
            val name = ArchiveEntry.pathnameUtf8(entry) ?: ArchiveEntry.pathname(entry)?.let(::decodeEntryName) ?: return null
            val isFile = ArchiveEntry.filetype(entry) == ArchiveEntry.AE_IFREG
            MihonArchiveEntry(
                name = name,
                isFile = isFile,
                size = if (ArchiveEntry.sizeIsSet(entry)) ArchiveEntry.size(entry) else null,
                modifiedAt = if (ArchiveEntry.mtimeIsSet(entry)) ArchiveEntry.mtime(entry) else null,
            )
        }
    }
}
