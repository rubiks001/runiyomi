package website.rubiks.runiyomi.local

import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.openZip

enum class ChapterKind { FOLDER, ARCHIVE, VIDEO }

/** [inside] is the folder or video within the archive at [path], when it isn't the whole archive. */
data class LocalChapter(val path: Path, val name: String, val kind: ChapterKind, val inside: Path? = null) {
    /** Different for every chapter, even when several share one archive. */
    val id: Path get() = if (inside == null) path else path / inside.toString().trimStart('/')
}

data class LocalManga(val path: Path, val title: String, val cover: Path?, val chapters: List<LocalChapter>)

/** The pages of a chapter and the file system to read them from. [key] identifies the chapter in image caches. */
class OpenChapter(val files: FileSystem, val pages: List<Path>, val key: String)

/** [problems] lists what could not be read; everything readable is still in [manga]. */
data class ScanResult(val manga: List<LocalManga>, val problems: List<String>)

/** What is directly inside the library folder. */
class TopLevel(val manga: List<Path>, val looseFiles: Boolean)

/** One manga as it is on disk. [folders] holds when each of its folders last changed. */
class ReadManga(val manga: LocalManga?, val folders: Map<Path, Long>, val problems: List<String>)

data class TrashEntry(val id: String, val originalPath: Path, internal val stored: Path)

/**
 * A folder of manga that can be read and changed.
 *
 * Any layout works: chapter folders, nested volumes, loose images, archives, or a mix.
 * Every change is limited to items inside [root]. The UI must warn before calling
 * [moveToTrash] or [deletePermanently], because both act on the user's real files.
 */
class LocalLibrary(
    private val fs: FileSystem,
    root: Path,
    private val now: () -> Long,
) {
    val root = root.normalized()
    private val trash = this.root / TRASH

    /** Reads everything. Use [LocalIndex] to read only what changed. */
    fun scan(): ScanResult {
        val top = topLevel()
        val read = (top.manga + listOfNotNull(root.takeIf { top.looseFiles })).map(::read)
        return ScanResult(read.mapNotNull { it.manga }, read.flatMap { it.problems })
    }

    /** Fails if the library folder can't be read, for example because an SD card was removed. */
    fun topLevel(): TopLevel {
        val children = fs.list(root).filterNot { it.name.startsWith(".") }.sortedWith(compareBy(NaturalOrder) { it.name })
        val (files, others) = children.partition { extension(it) in IMAGES || isVideo(it) }
        return TopLevel(
            manga = others.filter { isArchive(it) || isFolder(it) },
            looseFiles = files.isNotEmpty() || others.any { extension(it).isEmpty() && isImage(it) },
        )
    }

    /** Reads one item from [topLevel], or the loose files if [path] is the library folder itself. */
    fun read(path: Path): ReadManga {
        val problems = mutableListOf<String>()
        val folders = mutableMapOf<Path, Long>()
        val manga = when {
            path == root -> {
                folders[root] = modified(root) ?: 0
                val pages = list(root, problems).filter(::isPage)
                if (pages.isEmpty()) null
                else LocalManga(root, root.name, pages.firstOrNull { !isVideo(it) } ?: pages.first(), chaptersFrom(root, root.name, pages, ::stem))
            }
            isArchive(path) -> if (fs.exists(path)) LocalManga(path, stem(path), null, listOf(LocalChapter(path, stem(path), ChapterKind.ARCHIVE))) else null
            isFolder(path) -> readManga(path, folders, problems)
            else -> null
        }
        return ReadManga(manga, folders, problems)
    }

    /** When something was last added to, removed from or renamed in [folder], or null if it is gone. */
    fun modified(folder: Path): Long? = fs.metadataOrNull(folder)?.let { it.lastModifiedAtMillis ?: 0 }

    /** The [topLevel] items that a change to [path] can affect. */
    fun affectedBy(path: Path): Set<Path> {
        val inside = path.normalized().segments.drop(root.segments.size)
        return setOfNotNull(root, inside.firstOrNull()?.let { root / it })
    }

    /**
     * Splits an archive that holds a whole series into its chapters. Done when the manga is opened
     * instead of while scanning, because it has to look inside the file.
     */
    fun expand(manga: LocalManga): LocalManga {
        if (!isArchive(manga.path) || extension(manga.path) !in ZIPS) return manga
        val folders = pagesInZip(fs.openZip(manga.path)).groupBy { it.parent!! }
        val chapters = folders.flatMap { (folder, pages) ->
            val name = folder.segments.joinToString(" / ").ifEmpty { manga.title }
            if (pages.all(::isVideo)) {
                pages.map { LocalChapter(manga.path, stem(it), ChapterKind.VIDEO, it) }
            } else {
                listOf(LocalChapter(manga.path, name, ChapterKind.ARCHIVE, folder))
            }
        }.sortedWith(compareBy(NaturalOrder) { it.name })
        return if (chapters.size > 1 || chapters.any { it.kind == ChapterKind.VIDEO }) manga.copy(chapters = chapters) else manga
    }

    fun open(chapter: LocalChapter): OpenChapter {
        val path = chapter.path
        if (chapter.kind == ChapterKind.FOLDER) return OpenChapter(fs, pages(chapter), path.toString())
        if (!isArchive(path)) return OpenChapter(fs, listOf(path), path.toString())
        if (extension(path) !in ZIPS) throw IOException("${extension(path).uppercase()} files can't be opened yet")
        val zip = fs.openZip(path)
        val pages = when {
            chapter.kind == ChapterKind.VIDEO -> listOf(chapter.inside!!)
            chapter.inside != null -> pagesInZip(zip).filter { it.parent == chapter.inside }
            else -> pagesInZip(zip)
        }
        return OpenChapter(zip, pages, "$path@${fs.metadata(path).lastModifiedAtMillis}")
    }

    private fun pagesInZip(zip: FileSystem): List<Path> = zip.listRecursively("/".toPath())
        .filter { (extension(it) in IMAGES || isVideo(it)) && it.segments.none { part -> part.startsWith(".") || part == "__MACOSX" } }
        .sortedWith(compareBy(NaturalOrder) { it.toString() })
        .toList()

    /** A folder of only videos is a list of episodes. Anything else is one chapter, where videos are pages like any other. */
    private fun chaptersFrom(folder: Path, name: String, pages: List<Path>, episodeName: (Path) -> String): List<LocalChapter> =
        if (pages.all(::isVideo)) pages.map { LocalChapter(it, episodeName(it), ChapterKind.VIDEO) }
        else listOf(LocalChapter(folder, name, ChapterKind.FOLDER))

    /** Pages of a folder chapter, in reading order. */
    fun pages(chapter: LocalChapter): List<Path> {
        require(chapter.kind == ChapterKind.FOLDER) { "Archive pages are read by the archive reader" }
        val images = fs.list(chapter.path).filter { !it.name.startsWith(".") && isPage(it) }
        val pages = images.filterNot(::isCover).ifEmpty { images }
        return pages.sortedWith(compareBy(NaturalOrder) { it.name })
    }

    fun rename(path: Path, newName: String): Path {
        val source = requireEditable(path)
        val name = newName.trim()
        require(name.isNotEmpty() && !name.startsWith(".") && name.none { it in "/\\:*?\"<>|" || it < ' ' }) {
            "\"$newName\" can't be used as a file name"
        }
        val target = source.parent!! / name
        val onlyCaseChanged = source.name.equals(name, ignoreCase = true)
        if (!onlyCaseChanged && fs.exists(target)) throw IOException("\"$name\" already exists")
        fs.atomicMove(source, target)
        return target
    }

    fun moveToTrash(path: Path): TrashEntry {
        val source = requireEditable(path)
        if (!fs.exists(source)) throw IOException("${source.name} no longer exists")
        var number = now()
        while (fs.exists(trash / number.toString())) number++
        val folder = trash / number.toString()
        fs.createDirectories(folder)
        // Recorded before the move, so an interrupted delete can still be traced.
        fs.write(folder / ORIGIN) { writeUtf8(source.relativeTo(root).toString()) }
        val stored = folder / ITEM
        try {
            fs.atomicMove(source, stored)
        } catch (e: IOException) {
            fs.deleteRecursively(folder)
            throw e
        }
        return TrashEntry(folder.name, source, stored)
    }

    fun trashEntries(): List<TrashEntry> = fs.listOrNull(trash).orEmpty().mapNotNull { folder ->
        val origin = folder / ORIGIN
        val stored = folder / ITEM
        if (!fs.exists(origin) || !fs.exists(stored)) return@mapNotNull null
        TrashEntry(folder.name, root.resolve(fs.read(origin) { readUtf8() }, normalize = true), stored)
    }.sortedByDescending { it.id }

    fun restore(entry: TrashEntry): Path {
        val target = requireEditable(entry.originalPath)
        if (fs.exists(target)) throw IOException("${target.name} already exists, so it was not replaced")
        fs.createDirectories(target.parent!!)
        fs.atomicMove(entry.stored, target)
        fs.deleteRecursively(trash / entry.id)
        return target
    }

    fun emptyTrash() = fs.deleteRecursively(trash)

    fun deletePermanently(path: Path) = fs.deleteRecursively(requireEditable(path), mustExist = true)

    private fun readManga(folder: Path, folders: MutableMap<Path, Long>, problems: MutableList<String>): LocalManga? {
        val chapters = mutableListOf<LocalChapter>()
        collectChapters(folder, folder, 0, chapters, folders, problems)
        if (chapters.isEmpty()) return null
        chapters.sortWith(compareBy(NaturalOrder) { it.name })
        val cover = list(folder, problems = null).firstOrNull { isCover(it) && isImage(it) }
            ?: chapters.firstOrNull { it.kind == ChapterKind.FOLDER }?.let { pages(it).firstOrNull() }
            ?: chapters.firstOrNull { it.kind == ChapterKind.VIDEO }?.path
        return LocalManga(folder, folder.name, cover, chapters)
    }

    private fun collectChapters(
        manga: Path, folder: Path, depth: Int, into: MutableList<LocalChapter>, folders: MutableMap<Path, Long>, problems: MutableList<String>,
    ) {
        // Taken before reading, so a change made meanwhile is noticed next time.
        folders[folder] = modified(folder) ?: 0
        val children = list(folder, problems)
        for (child in children) {
            when {
                // Asking the system about every page is slow on phones, so files known by name are skipped.
                extension(child) in IMAGES || isVideo(child) -> continue
                isFolder(child) -> if (depth < MAX_DEPTH) {
                    collectChapters(manga, child, depth + 1, into, folders, problems)
                } else {
                    problems += "$child is nested too deeply"
                }
                isArchive(child) -> into += LocalChapter(child, chapterName(manga, child), ChapterKind.ARCHIVE)
            }
        }
        val pages = children.filter(::isPage)
        val withoutCover = pages.filterNot(::isCover)
        // A cover beside real chapters is not a chapter, but a folder holding only a cover still is.
        if (withoutCover.isNotEmpty() || (pages.isNotEmpty() && into.isEmpty())) {
            into += chaptersFrom(folder, chapterName(manga, folder), withoutCover.ifEmpty { pages }) { chapterName(manga, it) }
        }
    }

    private fun chapterName(manga: Path, path: Path): String {
        if (path == manga) return manga.name
        val parents = path.parent!!.relativeTo(manga).segments.filter { it != "." }
        val own = if (!isArchive(path) && !isVideo(path)) path.name else stem(path)
        return (parents + own).joinToString(" / ")
    }

    private fun list(folder: Path, problems: MutableList<String>?): List<Path> = try {
        fs.list(folder).filterNot { it.name.startsWith(".") }.sortedWith(compareBy(NaturalOrder) { it.name })
    } catch (e: IOException) {
        problems?.add("Could not read $folder: ${e.message}")
        emptyList()
    }

    // Links are not followed, so a scan can't loop and a delete can't reach outside the root.
    private fun isFolder(path: Path): Boolean =
        fs.metadataOrNull(path)?.let { it.isDirectory && it.symlinkTarget == null } == true

    private fun isPage(path: Path) = isImage(path) || isVideo(path)

    private fun isImage(path: Path): Boolean {
        val extension = extension(path)
        if (extension in IMAGES) return true
        return extension.isEmpty() && !isFolder(path) && hasImageHeader(path)
    }

    private fun hasImageHeader(path: Path): Boolean = try {
        val head = fs.read(path) { request(12); buffer.readByteString(minOf(12, buffer.size)) }.hex()
        head.startsWith("ffd8ff") || head.startsWith("89504e47") || head.startsWith("47494638") ||
            (head.startsWith("52494646") && head.endsWith("57454250"))
    } catch (_: IOException) {
        false
    }

    private fun isArchive(path: Path) = extension(path) in ARCHIVES && !isFolder(path)

    private fun isCover(path: Path) = stem(path).equals("cover", ignoreCase = true) && !isVideo(path)

    private fun extension(path: Path) = path.name.substringAfterLast('.', "").lowercase()

    private fun stem(path: Path) = path.name.substringBeforeLast('.')

    private fun requireEditable(path: Path): Path {
        val target = path.normalized()
        val inside = target.isAbsolute == root.isAbsolute && target.volumeLetter == root.volumeLetter &&
            target.segments.size > root.segments.size &&
            target.segments.subList(0, root.segments.size) == root.segments
        require(inside && target.segments[root.segments.size] != TRASH) { "$path is not an item in this library" }
        // A linked folder on the way there could lead outside the library.
        var parent = target.parent
        while (parent != null && parent != root) {
            require(fs.metadataOrNull(parent)?.symlinkTarget == null) { "$path is inside a linked folder" }
            parent = parent.parent
        }
        return target
    }

    companion object {
        fun isVideo(path: Path) = path.name.substringAfterLast('.', "").lowercase() in VIDEOS

        private const val TRASH = ".runiyomi-trash"
        private const val ORIGIN = "origin"
        private const val ITEM = "item"
        private const val MAX_DEPTH = 8
        private val VIDEOS = setOf("mp4", "m4v", "webm", "mkv", "mov", "3gp", "avi")
        private val IMAGES = setOf("jpg", "jpeg", "jfif", "png", "webp", "gif", "avif", "heic", "heif", "bmp", "jxl")
        private val ZIPS = setOf("cbz", "zip", "epub")
        private val ARCHIVES = setOf("cbz", "zip", "cbr", "rar", "cb7", "7z", "epub")
    }
}
