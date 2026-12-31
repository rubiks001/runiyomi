package runiyomi.trash

import android.content.Context
import android.net.Uri
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import runiyomi.local.ArchiveAccess
import runiyomi.local.ChapterEditor
import runiyomi.saved.SavedPage
import runiyomi.saved.SavedPages
import runiyomi.trash.TrashedItem.Kind
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.io.LocalFile
import tachiyomi.source.local.io.LocalMangaUrl
import tachiyomi.source.local.io.LocalSourceFileSystem
import tachiyomi.source.local.io.listLocalFiles
import tachiyomi.source.local.io.moveTo
import java.io.IOException
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/** Something in the trash. */
class Trashed(
    val item: TrashedItem,
    val deletedAt: Long,
    index: Int,
    internal val box: TrashBox,
    internal val entry: TrashBox.Entry,
) {
    val key: String = "${box.id}/${entry.id}/$index"

    internal val files: List<LocalFile> get() = item.names.mapNotNull(entry.files::get)
}

/** Offers to undo a deletion. [entries] are the ids of what it put in the trash. */
data class UndoNotice(val kind: Kind, val title: String, val count: Int, val entries: Set<String>, val at: Long)

/**
 * Where deleted local manga, chapters and pages and saved pictures go. Files of the local source are moved to a
 * hidden folder next to the manga, see [TrashBox]. Pictures are copied into the app, as Android decides where those are.
 */
@Inject
@SingleIn(AppScope::class)
class Trash(
    private val context: Context,
    private val fileSystem: LocalSourceFileSystem,
    private val localSource: LocalSource,
    private val savedPages: SavedPages,
    private val library: TrashLibrary,
    private val chapterEditor: ChapterEditor,
    private val archives: ArchiveAccess,
    private val preferences: TrashPreferences,
    @AppCoroutineScope private val scope: CoroutineScope,
) {

    // Two changes at once could move the same files
    private val mutex = Mutex()

    /** The last deletion, until it was offered to undo it. */
    val notice: StateFlow<UndoNotice?>
        field = MutableStateFlow<UndoNotice?>(null)

    /** Goes up whenever something was taken out of the trash. */
    val taken: StateFlow<Int>
        field = MutableStateFlow(0)

    private suspend fun <T> change(block: suspend () -> T): T =
        withContext(Dispatchers.IO) { mutex.withLock { block() } }

    private fun boxes(): List<TrashBox> = fileSystem.getRoots().map { (id, root) -> localBox(id, root) } + pictureBox()

    private fun localBox(folderId: String?, root: UniFile) = TrashBox(context, "local-${folderId ?: "main"}", root)

    // Left out of Android's backup, which has little room
    private fun pictureBox() = TrashBox(context, "pictures", UniFile.fromFile(context.noBackupFilesDir)!!)

    // Putting things in. All of these leave what they can't move where it was.

    /** @return the manga that are in the trash now. */
    suspend fun putManga(mangas: List<Manga>): List<Manga> = change {
        val moved = mutableListOf<Manga>()
        val now = now()
        mangas.groupBy { LocalMangaUrl.parse(it.url)?.first }.forEach { (folderId, group) ->
            val root = fileSystem.getRoots()[folderId] ?: return@forEach
            val folders = root.listLocalFiles(context).filter { it.isDirectory }.associateBy { it.name }
            val byName = group.associateBy { LocalMangaUrl.parse(it.url)?.second.orEmpty() }.filterKeys { it in folders }
            if (byName.isEmpty()) return@forEach
            val note = TrashNote(
                deletedAt = now,
                items = byName.map { (name, manga) ->
                    TrashedItem(
                        kind = Kind.MANGA,
                        title = manga.title,
                        names = listOf(name),
                        url = manga.url,
                        manga = library.save(manga),
                        chapters = library.saveChapters(manga.id).values.toList(),
                    )
                },
            )
            localBox(folderId, root).move(note, folders, from = root).forEach { moved += byName.getValue(it) }
        }
        moved.forEach { localSource.setDeleted(it.url, true) }
        moved.also { offerUndo(Kind.MANGA, moved.firstOrNull()?.title, moved.size, now) }
    }

    /**
     * @param canUndo whether to offer to undo it.
     * @return the chapters that are in the trash now, or were gone already.
     */
    suspend fun putChapters(manga: Manga, chapters: List<Chapter>, canUndo: Boolean = true): List<Chapter> = change {
        // Without its folder there's no telling a deleted chapter from storage that can't be reached
        val folder = fileSystem.getMangaDirectory(manga.url) ?: return@change emptyList()
        val folderId = LocalMangaUrl.parse(manga.url)?.first
        val root = fileSystem.getRoots()[folderId] ?: return@change emptyList()
        val inside = fileSystem.ownFiles(manga.url, folder.listLocalFiles(context))
        val names = chapters.associateWith { localSource.getChapterFiles(it.url, inside).map(LocalFile::name) }
        val (existing, gone) = chapters.partition { names.getValue(it).isNotEmpty() }
        if (existing.isEmpty()) return@change gone

        val now = now()
        val progress = library.saveChapters(manga.id, existing)
        val note = TrashNote(
            deletedAt = now,
            items = existing.map { chapter ->
                TrashedItem(
                    kind = Kind.CHAPTER,
                    title = chapter.name,
                    mangaTitle = manga.title,
                    names = names.getValue(chapter),
                    url = chapter.url,
                    chapters = listOfNotNull(progress[chapter.url]),
                )
            },
        )
        val moved = localBox(folderId, root).move(note, inside.associateBy { it.name }, from = folder)
        val deleted = existing.filter { chapter -> names.getValue(chapter).all { it in moved } }
        if (canUndo) offerUndo(Kind.CHAPTER, deleted.firstOrNull()?.name, deleted.size, now)
        deleted + gone
    }

    /**
     * @param names the files in the chapter's folder or archive.
     * @return how many of them are in the trash now.
     */
    suspend fun putPages(manga: Manga, chapterUrl: String, names: List<String>): Int = change {
        val file = fileSystem.getChapterFile(chapterUrl) ?: return@change 0
        val folderId = LocalMangaUrl.parse(manga.url)?.first
        val root = fileSystem.getRoots()[folderId] ?: return@change 0
        val now = now()
        val box = localBox(folderId, root)
        val moved = if (file.isDirectory) {
            val items = names.map {
                TrashedItem(Kind.PAGE, title = it, mangaTitle = manga.title, names = listOf(it), url = chapterUrl)
            }
            box.move(TrashNote(now, items), file.listLocalFiles(context).associateBy { it.name }, from = file).size
        } else {
            copyFromArchive(box, now, file, manga, chapterUrl, names)
        }
        moved.also { if (it > 0) offerUndo(Kind.PAGE, names.first().substringAfterLast('/'), it, now) }
    }

    /** Copies the pages to the trash and then writes the archive without them. */
    private suspend fun copyFromArchive(
        box: TrashBox,
        now: Long,
        archive: UniFile,
        manga: Manga,
        chapterUrl: String,
        names: List<String>,
    ): Int {
        val inTrash = names.withIndex().associate { (index, path) -> path to "${index + 1}-${path.substringAfterLast('/')}" }
        val note = TrashNote(
            deletedAt = now,
            items = names.map { path ->
                TrashedItem(
                    kind = Kind.PAGE,
                    title = path.substringAfterLast('/'),
                    mangaTitle = manga.title,
                    names = listOf(inTrash.getValue(path)),
                    url = chapterUrl,
                    path = path,
                )
            },
        )
        val paths = inTrash.entries.associate { it.value to it.key }
        val copied = box.add(note, inTrash.values.toList()) { name, content ->
            var isFound = false
            archives.forEachFile(archive) { entry, input ->
                if (isFound || entry.name != paths[name]) return@forEachFile
                val target = content.createFile(name) ?: throw IOException("Can't copy $name")
                target.openOutputStream().use { input.copyTo(it) }
                isFound = true
            }
            if (!isFound) throw IOException("$name is gone")
        }
        try {
            if (copied.size < names.size) throw IOException("Not all pages could be copied")
            chapterEditor.removePages(chapterUrl, names.toSet())
        } catch (e: Exception) {
            // They're all still in the archive
            box.list().filter { it.note.deletedAt == now }.forEach(box::delete)
            throw e
        }
        return names.size
    }

    private fun TrashBox.move(note: TrashNote, files: Map<String, LocalFile>, from: UniFile): Set<String> {
        return add(note, note.items.flatMap { it.names }) { name, content ->
            val file = files[name]?.file ?: throw IOException("$name is gone")
            file.moveTo(context, name, from = from, to = content)
        }
    }

    /** Pictures that were copied to the trash, by their uri, but may still have to be deleted. */
    class Copies internal constructor(internal val at: Long, internal val names: Map<String, String>) {
        operator fun contains(page: SavedPage) = page.uri in names
    }

    /** Copies the pictures, which the caller then deletes. After that, call [keepCopies] with those it did delete. */
    suspend fun copyPictures(pages: List<SavedPage>): Copies = change {
        val now = now()
        // Pictures of different manga can have the same name
        val names = pages.withIndex().associate { (index, page) -> "${index + 1}-${page.name}" to page }
        val note = TrashNote(
            deletedAt = now,
            items = names.map { (name, page) ->
                TrashedItem(Kind.PICTURE, title = page.name, mangaTitle = page.folder, names = listOf(name))
            },
        )
        val copied = pictureBox().add(note, names.keys.toList()) { name, content ->
            val file = content.createFile(name) ?: throw IOException("Can't copy $name")
            savedPages.read(names.getValue(name)).use { page -> file.openOutputStream().use { page.inputStream().copyTo(it) } }
        }
        Copies(now, copied.associateBy { names.getValue(it).uri })
    }

    suspend fun keepCopies(copies: Copies, deleted: List<SavedPage>) = change {
        val kept = deleted.mapNotNullTo(mutableSetOf()) { copies.names[it.uri] }
        val box = pictureBox()
        box.list().filter { it.note.deletedAt == copies.at }.forEach { entry ->
            val names = entry.files.keys.filter { it !in kept }
            if (names.isNotEmpty()) box.delete(entry, names)
        }
        offerUndo(Kind.PICTURE, deleted.firstOrNull()?.name, kept.size, copies.at)
    }

    // Undoing

    private fun offerUndo(kind: Kind, title: String?, count: Int, at: Long) {
        if (count > 0) notice.value = UndoNotice(kind, title.orEmpty(), count, setOf("$at-"), at)
    }

    fun dismiss(notice: UndoNotice) {
        this.notice.update { if (it == notice) null else it }
    }

    /** Finishes even if the screen it was asked on is closed. */
    suspend fun undo(notice: UndoNotice): Boolean {
        dismiss(notice)
        return scope.async {
            try {
                restore(list().filter { trashed -> notice.entries.any { trashed.entry.id.startsWith(it) } })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
                false
            }
        }.await()
    }

    // Looking through it

    suspend fun list(): List<Trashed> = change { listAll() }

    private fun listAll(): List<Trashed> = boxes().flatMap { box ->
        box.list().flatMap { entry ->
            entry.note.items
                .mapIndexed { index, item -> Trashed(item, entry.note.deletedAt, index, box, entry) }
                .filter { it.files.isNotEmpty() }
        }
    }

    /** Counts everything inside, which takes a moment for manga with many chapters. */
    suspend fun getSize(trashed: Trashed): Long = withContext(Dispatchers.IO) {
        fun size(file: LocalFile): Long =
            if (file.isDirectory) file.file?.listLocalFiles(context).orEmpty().sumOf(::size) else file.size
        trashed.files.sumOf(::size)
    }

    /** An image that shows what it is: the page or picture itself, or the manga's cover. */
    suspend fun getPreview(trashed: Trashed): Uri? = withContext(Dispatchers.IO) {
        val file = trashed.files.firstOrNull() ?: return@withContext null
        when (trashed.item.kind) {
            Kind.PAGE, Kind.PICTURE -> file.uri
            Kind.MANGA -> file.file?.listLocalFiles(context)
                ?.find { !it.isDirectory && it.nameWithoutExtension.equals("cover", ignoreCase = true) }?.uri
            Kind.CHAPTER -> null
        }
    }

    // Taking things out

    /** @return whether everything could be restored. What couldn't is still in the trash. */
    suspend fun restore(items: List<Trashed>): Boolean = change {
        // Folders come back before what was in them
        val sorted = items.sortedBy { it.item.kind.ordinal }
        val chapters = mutableMapOf<String, MutableList<SavedChapter>>()
        var succeeded = true
        // As read when the trash was listed, while each entry loses files along the way
        val inArchives = sorted.filter { it.item.path != null }
        (sorted - inArchives.toSet()).forEach { trashed ->
            try {
                when (trashed.item.kind) {
                    Kind.MANGA -> restoreManga(trashed)
                    Kind.CHAPTER -> {
                        val mangaUrl = LocalMangaUrl.splitChapter(trashed.item.url)!!.first
                        chapters.getOrPut(mangaUrl) { mutableListOf() } += restoreChapter(trashed, mangaUrl)
                    }
                    Kind.PAGE -> trashed.box.takeOut(trashed.entry, trashed.item.names, findChapterFolder(trashed))
                    Kind.PICTURE -> restorePicture(trashed)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Can't restore ${trashed.item.title}" }
                succeeded = false
            }
        }
        inArchives.groupBy { it.item.url }.forEach { (chapterUrl, pages) ->
            // All at once, as the archive is written again each time
            try {
                restoreToArchive(chapterUrl, pages)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Can't restore the pages of $chapterUrl" }
                succeeded = false
            }
        }
        chapters.forEach { (mangaUrl, restored) ->
            updateLibrary { library.restore(mangaUrl, title = "", saved = null, chapters = restored) }
        }
        taken.update { it + 1 }
        succeeded
    }

    private suspend fun restoreManga(trashed: Trashed) {
        val item = trashed.item
        val oldName = item.names.single()
        val name = trashed.box.takeOut(trashed.entry, item.names, trashed.box.root)[oldName] ?: return
        val url = LocalMangaUrl.create(LocalMangaUrl.parse(item.url)?.first, name)
        localSource.setDeleted(url, false)
        val chapters = item.chapters.map { it.copy(url = "$url/${it.url.substringAfter('/')}") }
        updateLibrary { library.restore(url, item.title, item.manga ?: SavedManga(), chapters) }
    }

    private fun restoreChapter(trashed: Trashed, mangaUrl: String): List<SavedChapter> {
        val item = trashed.item
        val names = trashed.box.takeOut(trashed.entry, item.names, findMangaFolder(trashed.box, mangaUrl))
        val oldName = LocalMangaUrl.splitChapter(item.url)!!.second
        // Images without a chapter folder are one chapter, whatever they're called
        val name = if (oldName == LocalMangaUrl.LOOSE_PAGES) oldName else names[oldName] ?: return emptyList()
        return item.chapters.map { it.copy(url = "$mangaUrl/$name") }
    }

    private suspend fun restoreToArchive(chapterUrl: String, pages: List<Trashed>) {
        // Made again if it's gone by now
        val (mangaUrl, _) = LocalMangaUrl.splitChapter(chapterUrl)!!
        findMangaFolder(pages.first().box, mangaUrl)
        chapterEditor.addPages(chapterUrl, pages.associate { it.item.path!! to it.files.single() })
        pages.forEach { it.box.delete(it.entry, it.item.names) }
    }

    private fun restorePicture(trashed: Trashed) {
        val file = trashed.files.single()
        savedPages.restore(trashed.item.title, trashed.item.mangaTitle) { file.file!!.openInputStream() }
        trashed.box.delete(trashed.entry, trashed.item.names)
    }

    /** Folders that are gone by now are made again, so nothing in the trash is ever stuck there. */
    private fun findMangaFolder(box: TrashBox, mangaUrl: String): UniFile {
        val name = LocalMangaUrl.parse(mangaUrl)!!.second
        localSource.setDeleted(mangaUrl, false)
        // What lay directly in the user's folder goes back there
        if (name == LocalMangaUrl.LOOSE_FILES) return box.root
        return box.root.createDirectory(name) ?: throw IOException("Can't make $name")
    }

    private fun findChapterFolder(trashed: Trashed): UniFile {
        val (mangaUrl, name) = LocalMangaUrl.splitChapter(trashed.item.url)!!
        val folder = findMangaFolder(trashed.box, mangaUrl)
        if (name == LocalMangaUrl.LOOSE_PAGES) return folder
        return folder.createDirectory(name) ?: throw IOException("Can't make $name")
    }

    /** The files are back already, so a library that can't be updated right now isn't a failure. */
    private suspend fun updateLibrary(update: suspend () -> Unit) {
        try {
            update()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
        }
    }

    /** Only call this once the user has confirmed it. */
    suspend fun deleteForever(items: List<Trashed>): Boolean = change {
        items.map { it.box.delete(it.entry, it.item.names) }.all { it }
    }

    /** Only call this once the user has confirmed it. */
    suspend fun empty(): Boolean = change { boxes().map { it.empty() }.all { it } }

    /** Deletes what has been in the trash for longer than the user wants to keep it. Looks once a day at most. */
    suspend fun deleteExpired(now: Long = now()) = change {
        val keepDays = preferences.keepDays.get()
        val sinceLast = now - preferences.lastCleanup.get()
        if (keepDays <= 0 || sinceLast in 0..<1.days.inWholeMilliseconds) return@change
        val limit = now - keepDays.days.inWholeMilliseconds
        boxes().forEach { box -> box.list().filter { it.note.deletedAt < limit }.forEach(box::delete) }
        preferences.lastCleanup.set(now)
    }

    private fun now() = Clock.System.now().toEpochMilliseconds()
}
