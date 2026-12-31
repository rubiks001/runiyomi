package runiyomi.local

import android.content.Context
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import mihon.core.archive.ArchiveEntry
import mihon.core.archive.EpubReader
import mihon.core.archive.ZipWriter
import mihon.core.archive.archiveReader
import java.io.Closeable
import java.io.InputStream

/** Reads archives of any kind and writes new ones, apart from the rest as this needs a real phone. */
@Inject
@ContributesBinding(AppScope::class)
class ArchiveFiles(private val context: Context) : ArchiveAccess {

    override fun forEachFile(archive: UniFile, onFile: (ArchiveEntry, InputStream) -> Unit) {
        archive.archiveReader(context).use { it.forEachFile(onFile) }
    }

    override fun getEpubPages(epub: UniFile): List<String> {
        return epub.archiveReader(context).use { EpubReader(it).getImagesFromPages() }
    }

    override fun write(file: UniFile): ArchiveAccess.Writer {
        val zip = ZipWriter(context, file)
        return object : ArchiveAccess.Writer, Closeable by zip {
            override fun write(name: String, size: Long?, modifiedAt: Long?, input: InputStream) {
                zip.write(name, size, modifiedAt, input)
            }
        }
    }
}

interface ArchiveAccess {

    /** Goes through all files once. The stream only works until [onFile] returns. */
    fun forEachFile(archive: UniFile, onFile: (ArchiveEntry, InputStream) -> Unit)

    /** The paths of the images in an EPUB, in the order of the book. */
    fun getEpubPages(epub: UniFile): List<String>

    /** Writes a CBZ or ZIP file from the start. */
    fun write(file: UniFile): Writer

    interface Writer : Closeable {
        /** @param modifiedAt in seconds since 1970. */
        fun write(name: String, size: Long?, modifiedAt: Long?, input: InputStream)
    }
}
