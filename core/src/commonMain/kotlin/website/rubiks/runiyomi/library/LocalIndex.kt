package website.rubiks.runiyomi.library

import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import website.rubiks.runiyomi.db.RuniyomiDatabase
import website.rubiks.runiyomi.local.*

/** One manga in the library grid. */
data class LibraryItem(val path: Path, val title: String, val cover: Path?, val chapterCount: Int)

/**
 * Keeps what is in [library] in the database, so it can be shown at once and only folders that
 * changed have to be read again. The files are always the truth: the index can be rebuilt from them.
 */
class LocalIndex(database: RuniyomiDatabase, private val library: LocalLibrary, private val now: () -> Long) {
    private val queries = database.libraryQueries
    private val root = library.root.toString()

    fun manga(): List<LibraryItem> = queries.localManga(root) { path, title, cover, chapters ->
        LibraryItem(path.toPath(), title, cover?.toPath(), chapters.toInt())
    }.executeAsList()

    fun get(path: Path): LocalManga? {
        val row = queries.localMangaByPath(path.toString()).executeAsOneOrNull() ?: return null
        val chapters = queries.chaptersOf(row.id).executeAsList()
            .map { LocalChapter(it.url.toPath(), it.name, ChapterKind.valueOf(it.kind!!)) }
        return LocalManga(path, row.title, row.cover?.toPath(), chapters)
    }

    /**
     * Brings the index up to date and returns what couldn't be read. Stops early once [active] is
     * false, keeping what was done so far. [onProgress] is called after each saved group.
     */
    fun sync(active: () -> Boolean = { true }, onProgress: () -> Unit = {}): List<String> {
        val top = try {
            library.topLevel()
        } catch (e: IOException) {
            // Nothing is removed here: the folder may only be missing for now, like an SD card that was taken out.
            return listOf("Could not read $root: ${e.message}")
        }
        val problems = mutableListOf<String>()
        val current = top.manga + listOfNotNull(library.root.takeIf { top.looseFiles })
        val known = queries.localPaths(root).executeAsList().toHashSet()
        val folders = queries.localFolders(root).executeAsList().groupBy { it.manga }
        queries.transaction {
            queries.deleteOtherRoots(root)
            for (gone in known - current.map { it.toString() }.toSet()) queries.deleteLocalManga(gone)
        }
        // Archives have no folders, and a changed archive is read again whenever it is opened.
        val changed = current.asSequence().filter { path ->
            val key = path.toString()
            key !in known || folders[key].orEmpty().any { library.modified(it.path.toPath()) != it.modified }
        }
        for (group in changed.chunked(GROUP)) {
            val read = group.takeWhile { active() }.map { it to library.read(it) }
            queries.transaction { for ((path, result) in read) save(path, result) }
            read.flatMapTo(problems) { it.second.problems }
            if (!active()) break
            onProgress()
        }
        return problems
    }

    /** Reads [paths] again straight away, after the app itself changed them. */
    fun refresh(paths: Set<Path>) {
        val read = paths.map { it to library.read(it) }
        queries.transaction { for ((path, result) in read) save(path, result) }
    }

    private fun save(path: Path, result: ReadManga) {
        queries.deleteLocalManga(path.toString())
        val manga = result.manga ?: return
        queries.insertLocalManga(path.toString(), manga.title, NaturalOrder.key(manga.title), manga.cover?.toString(), root)
        val id = queries.lastInsertedId().executeAsOne()
        manga.chapters.forEachIndexed { position, chapter ->
            queries.insertLocalChapter(id, chapter.path.toString(), chapter.name, position.toLong(), chapter.kind.name)
        }
        // Some storage only records time to two seconds, so a folder changed just now could change again
        // without looking different. Those, and any with problems, are checked again next time.
        val settled = now() - SETTLE_MILLIS
        for ((folder, modified) in result.folders) {
            queries.insertFolder(folder.toString(), id, if (result.problems.isEmpty() && modified < settled) modified else UNSETTLED)
        }
    }

    private companion object {
        const val GROUP = 50
        const val SETTLE_MILLIS = 3_000
        const val UNSETTLED = -1L
    }
}
