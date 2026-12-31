package runiyomi.local

import android.content.Context
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import eu.kanade.tachiyomi.util.storage.DiskUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import mihon.core.archive.ArchiveEntry
import runiyomi.pages.PageArranger
import runiyomi.pages.PageJoin
import runiyomi.pages.PageOrder
import runiyomi.pages.PageOrders
import runiyomi.trash.TrashBox
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.core.common.util.system.VideoUtil
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.io.FileSwap
import tachiyomi.source.local.io.Format
import tachiyomi.source.local.io.LocalFile
import tachiyomi.source.local.io.LocalMangaUrl
import tachiyomi.source.local.io.LocalSourceFileSystem
import tachiyomi.source.local.io.listLocalFiles
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.CRC32

/** What the pages of a chapter are kept in. */
enum class ChapterFormat { ARCHIVE, FOLDER }

/**
 * Writes the files of local chapters anew: in another format, several as one, or an archive with other pages.
 *
 * Every new file is read back and compared before anything happens to the old one. If something goes wrong on the way,
 * the new one is deleted again and the old one stays as it was. Only [removePages] and [addPages] replace a file, the
 * others leave it to the caller to put the old ones in the trash.
 */
@Inject
@SingleIn(AppScope::class)
class ChapterEditor(
    private val context: Context,
    private val fileSystem: LocalSourceFileSystem,
    private val localSource: LocalSource,
    private val archives: ArchiveAccess,
    private val pageOrders: PageOrders,
    private val readerPreferences: ReaderPreferences,
) {

    // They would write to the same place
    private val mutex = Mutex()

    /** A new chapter. The order and the joined pages still have to be saved, once the old ones aren't needed any more. */
    class Written(val url: String, val order: List<String>?, val joins: List<PageJoin>, val pageCounts: List<Int>)

    /** @return null if the chapter has this format already. */
    suspend fun convert(chapterUrl: String, format: ChapterFormat): Written? = change {
        val (mangaUrl, fileName) = splitUrl(chapterUrl)
        val chapter = open(chapterUrl)
        if (chapter.isAlready(format)) return@change null
        val base = when {
            fileName == LocalMangaUrl.LOOSE_PAGES -> LocalMangaUrl.parse(mangaUrl)!!.second
            chapter.isFolder -> fileName
            else -> fileName.substringBeforeLast('.')
        }
        val names = when {
            chapter.isBook -> numbered(chapter.pages)
            format == ChapterFormat.FOLDER -> flatNames(chapter.files)
            else -> chapter.files.associateWith { it }
        }
        write(mangaUrl, base, format, listOf(chapter to names))
    }

    /**
     * Makes one chapter of several, with the pages of the first one first.
     *
     * @param onPage called after every page with how many there are by then, and in the end.
     */
    suspend fun merge(
        mangaUrl: String,
        chapterUrls: List<String>,
        name: String,
        format: ChapterFormat,
        onPage: (Int, Int) -> Unit = { _, _ -> },
    ): Written = change {
        val chapters = chapterUrls.map(::open)
        var start = 0
        val total = chapters.sumOf { it.pages.size }
        val named = chapters.map { chapter ->
            chapter to numbered(chapter.pages, start, total).also { start += it.size }
        }
        write(mangaUrl, DiskUtil.buildValidFilename(name.trim()), format, named, onPage)
    }

    /** Takes the pages called [names] out of an archive for good. There has to be a page left. */
    suspend fun removePages(chapterUrl: String, names: Set<String>) = change {
        val chapter = open(chapterUrl)
        if (chapter.pages.all { it in names }) throw IOException("No page would be left")
        rewrite(chapterUrl) { writer ->
            val rest = names.toMutableSet()
            archives.forEachFile(chapter.file) { entry, input ->
                if (entry.name in names) rest -= entry.name else writer.write(entry, input)
            }
            if (rest.isNotEmpty()) throw IOException("There's no ${rest.first()}")
        }
    }

    /** Puts pages in an archive, which is made if it's gone. One that has the name of another page gets a number. */
    suspend fun addPages(chapterUrl: String, pages: Map<String, LocalFile>) = change {
        val old = fileSystem.getChapterFile(chapterUrl)
        rewrite(chapterUrl) { writer ->
            val taken = mutableSetOf<String>()
            if (old != null) {
                archives.forEachFile(old) { entry, input ->
                    writer.write(entry, input)
                    taken += entry.name.lowercase()
                }
            }
            pages.forEach { (path, page) ->
                val folder = path.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
                val inFolder = taken.filter { it.startsWith(folder.lowercase()) }
                    .mapTo(mutableSetOf()) { it.drop(folder.length) }
                val name = folder + TrashBox.freeName(path.substringAfterLast('/'), isDirectory = false, inFolder)
                taken += name.lowercase()
                val file = page.file ?: throw IOException("${page.name} is gone")
                file.openInputStream().use { writer.write(name, page.size, page.lastModified / 1000, it) }
            }
        }
    }

    private suspend fun <T> change(block: suspend () -> T): T =
        withContext(Dispatchers.IO) { mutex.withLock { block() } }

    // Reading

    /**
     * @param files the names of all files that are worth keeping.
     * @param pages the names of the pages, in the order they're read in.
     */
    private inner class Source(
        val url: String,
        val file: UniFile,
        val files: List<String>,
        val pages: List<String>,
        val isFolder: Boolean,
        val isBook: Boolean = false,
        private val inFolder: Map<String, LocalFile> = emptyMap(),
    ) {
        fun isAlready(format: ChapterFormat) = when (format) {
            ChapterFormat.ARCHIVE -> !isFolder && !isBook && file.name.orEmpty().endsWith(".cbz", ignoreCase = true)
            // Images without a chapter folder can still get one
            ChapterFormat.FOLDER -> isFolder && !url.endsWith("/${LocalMangaUrl.LOOSE_PAGES}")
        }

        fun read(onFile: (ArchiveEntry, InputStream) -> Unit) {
            if (!isFolder) return archives.forEachFile(file, onFile)
            inFolder.values.forEach { local ->
                val entry = ArchiveEntry(local.name, isFile = true, local.size, local.lastModified / 1000)
                (local.file ?: throw IOException("${local.name} is gone")).openInputStream().use { onFile(entry, it) }
            }
        }
    }

    private fun open(chapterUrl: String): Source {
        val file = fileSystem.getChapterFile(chapterUrl) ?: throw IOException("The chapter is gone")
        val arranger = readerPreferences.pageArranger(pageOrders.get(chapterUrl))
        return when (Format.valueOf(file)) {
            is Format.Directory -> {
                val all = file.listLocalFiles(context)
                val isLoose = chapterUrl.endsWith("/${LocalMangaUrl.LOOSE_PAGES}")
                // They aren't shown as pages, so nobody would notice that they weren't taken along
                val inner = all.firstOrNull { it.isDirectory && !it.isHidden }
                if (!isLoose && inner != null) throw IOException("There's a folder in it: ${inner.name}")
                val files = (if (isLoose) localSource.getChapterFiles(chapterUrl, all) else all)
                    .filter { !it.isDirectory && !it.isHidden }
                val pages = files.filter { page -> isPage(page.name) { page.file!!.openInputStream() } }
                    .let { found -> arranger.arrange(found) { PageArranger.Info(it.name, it.lastModified, it.size) } }
                Source(
                    url = chapterUrl,
                    file = file,
                    files = files.map { it.name },
                    pages = pages.map { it.name },
                    isFolder = true,
                    inFolder = files.associateBy { it.name },
                )
            }
            is Format.Archive -> {
                val files = mutableSetOf<String>()
                val pages = mutableListOf<String>()
                archives.forEachFile(file) { entry, input ->
                    if (isJunk(entry.name)) return@forEachFile
                    // Only one of them could be kept
                    if (!files.add(entry.name)) throw IOException("There are two files called ${entry.name}")
                    if (isPage(entry.name) { input }) pages += entry.name
                }
                Source(chapterUrl, file, files.toList(), arranger.arrange(pages) { PageArranger.Info(it) }, isFolder = false)
            }
            is Format.Epub -> {
                val pages = archives.getEpubPages(file).distinct()
                Source(chapterUrl, file, pages, pages, isFolder = false, isBook = true)
            }
            is Format.Video -> throw IOException("Videos stay as they are")
        }
    }

    private fun isPage(name: String, open: () -> InputStream) = VideoUtil.isVideo(name) || ImageUtil.isImage(name, open)

    /** What computers add to archives without being asked. */
    private fun isJunk(path: String) = path.startsWith("__MACOSX/") || path.substringAfterLast('/').startsWith('.')

    // Writing

    private suspend fun write(
        mangaUrl: String,
        base: String,
        format: ChapterFormat,
        chapters: List<Pair<Source, Map<String, String>>>,
        onPage: (Int, Int) -> Unit = { _, _ -> },
    ): Written {
        if (chapters.any { it.first.pages.isEmpty() }) throw IOException("There are no pages")
        val folder = fileSystem.getMangaDirectory(mangaUrl) ?: throw IOException("The manga is gone")
        val taken = FileSwap.list(folder, context).mapTo(mutableSetOf()) { it.name.lowercase() }
        val name = TrashBox.freeName(
            name = if (format == ChapterFormat.ARCHIVE) "$base.cbz" else base,
            isDirectory = format == ChapterFormat.FOLDER,
            taken = taken,
        )
        val count = chapters.sumOf { it.second.size }
        val coroutineContext = kotlin.coroutines.coroutineContext

        createNew(folder, format) { writer ->
            chapters.forEach { (chapter, names) ->
                val rest = names.toMutableMap()
                chapter.read { entry, input ->
                    coroutineContext.ensureActive()
                    val newName = rest.remove(entry.name) ?: return@read
                    writer.write(newName, entry.size, entry.modifiedAt, input)
                    onPage(writer.written.size, count)
                }
                if (rest.isNotEmpty()) throw IOException("${rest.keys.first()} can't be read")
            }
        }.also { if (!it.renameTo(name)) it.fail(IOException("Can't name it $name")) }

        val pages = chapters.flatMap { (chapter, names) -> chapter.pages.map(names::getValue) }
        val joins = chapters.map { (chapter, names) ->
            pageOrders.getJoins(chapter.url).mapNotNull { join ->
                val parts = join.names.mapNotNull(names::get)
                if (parts.size > 1) join.copy(names = parts) else null
            }
        }
        val isUsualOrder = readerPreferences.pageOrder.get() == PageOrder.NAME &&
            readerPreferences.pageArranger(null).arrange(pages) { PageArranger.Info(it) } == pages
        return Written(
            url = "$mangaUrl/$name",
            order = pages.takeIf { !isUsualOrder },
            joins = joins.flatten(),
            pageCounts = chapters.mapIndexed { index, (chapter, _) ->
                chapter.pages.size - joins[index].sumOf { it.names.size - 1 }
            },
        )
    }

    /** Writes the archive again with what [fill] puts in it, and has it take the place of the old one. */
    private fun rewrite(chapterUrl: String, fill: (CheckedWriter) -> Unit) {
        val (mangaUrl, name) = splitUrl(chapterUrl)
        if (!canEdit(name)) throw IOException("Only CBZ and ZIP can be changed")
        val folder = fileSystem.getMangaDirectory(mangaUrl) ?: throw IOException("The manga is gone")
        FileSwap.list(folder, context)
        val new = createNew(folder, ChapterFormat.ARCHIVE, fill)
        try {
            val old = folder.findFile(name)
            if (old != null) FileSwap.replace(old, new, name) else if (!new.renameTo(name)) throw IOException("Can't make $name")
        } catch (e: Exception) {
            new.fail(e)
        }
    }

    /** @return a complete file or folder that was read back, still under a hidden name. */
    private fun createNew(folder: UniFile, format: ChapterFormat, fill: (CheckedWriter) -> Unit): UniFile {
        // Left behind if the app was stopped
        folder.findFile(FileSwap.NEW)?.delete()
        val isFolder = format == ChapterFormat.FOLDER
        val new = (if (isFolder) folder.createDirectory(FileSwap.NEW) else folder.createFile(FileSwap.NEW))
            ?: throw IOException("Can't write to the folder")
        try {
            val writer = CheckedWriter(if (isFolder) FolderWriter(new) else archives.write(new))
            writer.target.use { fill(writer) }
            check(new, isFolder, writer.written)
        } catch (e: Throwable) {
            new.fail(e)
        }
        return new
    }

    private fun UniFile.fail(reason: Throwable): Nothing {
        delete()
        throw reason
    }

    /** Reads what was written, as a full phone or a bad memory card don't always say so. */
    private fun check(new: UniFile, isFolder: Boolean, written: Map<String, Fingerprint>) {
        if (written.isEmpty()) throw IOException("Nothing was written")
        val found = mutableMapOf<String, Fingerprint>()
        if (isFolder) {
            new.listLocalFiles(context).forEach { local ->
                found[local.name] = local.file!!.openInputStream().use { Counted(it).apply { finish() }.fingerprint }
            }
        } else {
            archives.forEachFile(new) { entry, input -> found[entry.name] = Counted(input).apply { finish() }.fingerprint }
        }
        if (found != written) throw IOException("What was written is damaged")
    }

    private data class Fingerprint(val size: Long, val sum: Long)

    /** Remembers what went through it. */
    private class Counted(input: InputStream) : FilterInputStream(input) {
        private val crc = CRC32()
        private var size = 0L

        val fingerprint get() = Fingerprint(size, crc.value)

        override fun read(): Int = super.read().also {
            if (it >= 0) {
                crc.update(it)
                size++
            }
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also {
            if (it > 0) {
                crc.update(b, off, it)
                size += it
            }
        }

        fun finish() {
            val buffer = ByteArray(64 * 1024)
            while (read(buffer) >= 0) {}
        }
    }

    private class CheckedWriter(val target: ArchiveAccess.Writer) {
        val written = mutableMapOf<String, Fingerprint>()

        fun write(entry: ArchiveEntry, input: InputStream) = write(entry.name, entry.size, entry.modifiedAt, input)

        fun write(name: String, size: Long?, modifiedAt: Long?, input: InputStream) {
            if (name in written) throw IOException("There are two files called $name")
            val counted = Counted(input)
            target.write(name, size, modifiedAt, counted)
            if (size != null && size != counted.fingerprint.size) throw IOException("$name isn't complete")
            written[name] = counted.fingerprint
        }
    }

    private class FolderWriter(private val folder: UniFile) : ArchiveAccess.Writer {
        override fun write(name: String, size: Long?, modifiedAt: Long?, input: InputStream) {
            val file = folder.createFile(name) ?: throw IOException("Can't write $name")
            file.openOutputStream().use { input.copyTo(it, 64 * 1024) }
        }

        override fun close() = Unit
    }

    private fun splitUrl(chapterUrl: String) = LocalMangaUrl.splitChapter(chapterUrl) ?: throw IOException("Not a chapter")

    companion object {
        private val EDITABLE = setOf("cbz", "zip")

        /** Whether pages can be taken out of this archive, or put in it. Others have to be converted first. */
        fun canEdit(fileName: String) = fileName.substringAfterLast('.', "").lowercase() in EDITABLE

        /** Names for a chapter's [pages] that keep them in order: 001.jpg, 002.jpg and so on, by their old names. */
        internal fun numbered(pages: List<String>, start: Int = 0, total: Int = pages.size): Map<String, String> {
            val digits = total.toString().length.coerceAtLeast(3)
            return pages.withIndex().associate { (index, path) ->
                val extension = path.substringAfterLast('/').substringAfterLast('.', "").lowercase()
                val number = (start + index + 1).toString().padStart(digits, '0')
                path to if (extension.isEmpty()) number else "$number.$extension"
            }
        }

        /** Names for files that were in folders inside an archive, to have all of them in one folder. */
        internal fun flatNames(paths: List<String>): Map<String, String> {
            // Pages of different folders have to stay apart, and in the same order
            val isOneFolder = paths.distinctBy { it.substringBeforeLast('/', "") }.size == 1
            val taken = mutableSetOf<String>()
            return paths.associateWith { path ->
                val name = if (isOneFolder) path.substringAfterLast('/') else path.replace("/", " - ")
                TrashBox.freeName(DiskUtil.buildValidFilename(name), isDirectory = false, taken)
                    .also { taken += it.lowercase() }
            }
        }
    }
}
