package runiyomi.local

import dev.zacsweers.metro.Inject
import eu.kanade.domain.manga.interactor.UpdateManga
import eu.kanade.domain.manga.model.toSManga
import kotlinx.coroutines.CancellationException
import logcat.LogPriority
import mihon.domain.source.interactor.UpdateMangaFromRemote
import runiyomi.pages.PageOrders
import runiyomi.trash.SavedChapter
import runiyomi.trash.Trash
import runiyomi.trash.TrashLibrary
import runiyomi.trash.TrashPreferences
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaRemoteUpdate
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.isLocal

/**
 * Changes the real files of local manga and keeps the library in step with them. What's deleted goes to the
 * [Trash], unless the user turned that off. Then it's gone for good.
 * Everything here that deletes must only be reached after the user confirmed it.
 */
@Inject
class ManageLocalManga(
    private val localSource: LocalSource,
    private val chapterRepository: ChapterRepository,
    private val mangaRepository: MangaRepository,
    private val updateManga: UpdateManga,
    private val updateMangaFromRemote: UpdateMangaFromRemote,
    private val pageOrders: PageOrders,
    private val trash: Trash,
    private val trashLibrary: TrashLibrary,
    private val chapterEditor: ChapterEditor,
    private val trashPreferences: TrashPreferences,
) {

    /**
     * @param toTrash only given if the user chose between the trash and deleting for good.
     * @return the number of chapters that couldn't be deleted.
     */
    suspend fun deleteChapters(
        manga: Manga,
        chapters: List<Chapter>,
        toTrash: Boolean = trashPreferences.isEnabled.get(),
    ): Int {
        if (!manga.isLocal()) return chapters.size
        val own = chapters.filter { it.mangaId == manga.id }
        val deleted = if (toTrash) {
            trash.putChapters(manga, own)
        } else {
            own.filter { localSource.deleteChapter(it.url) }
        }
        removeFromLibrary(deleted)
        return chapters.size - deleted.size
    }

    /** For chapters whose files Android itself deleted after asking the user. */
    suspend fun forgetChapters(chapters: List<Chapter>) = removeFromLibrary(chapters)

    /** @return whether all of them could be deleted. */
    suspend fun deleteManga(mangas: List<Manga>): Boolean {
        val local = mangas.filter { it.isLocal() }
        val deleted = if (trashPreferences.isEnabled.get()) {
            trash.putManga(local)
        } else {
            local.filter { localSource.deleteManga(it.url) }.onEach { localSource.setDeleted(it.url, true) }
        }
        deleted.forEach { manga ->
            removeFromLibrary(chapterRepository.getChapterByMangaId(manga.id))
            updateManga.awaitUpdateFavorite(manga.id, false)
        }
        return deleted.size == mangas.size
    }

    /**
     * @param names the pages' files in the chapter's folder or archive.
     * @param toTrash only given if the user chose between the trash and deleting for good.
     * @return whether all of them could be deleted.
     */
    suspend fun deletePages(
        manga: Manga,
        chapterUrl: String,
        names: List<String>,
        toTrash: Boolean = trashPreferences.isEnabled.get(),
    ): Boolean {
        if (!manga.isLocal() || names.isEmpty()) return false
        return when {
            toTrash -> trash.putPages(manga, chapterUrl, names) == names.size
            ChapterEditor.canEdit(chapterUrl) && localSource.isFile(chapterUrl) -> {
                chapterEditor.removePages(chapterUrl, names.toSet())
                true
            }
            else -> names.map { localSource.deletePage(chapterUrl, it) }.all { it }
        }
    }

    /**
     * Writes the chapters anew in another [format]. They keep their reading progress, and the old files go to the trash.
     *
     * @return the number of chapters that couldn't be converted, which are still as they were.
     */
    suspend fun convertChapters(
        manga: Manga,
        chapters: List<Chapter>,
        format: ChapterFormat,
        onProgress: (Float) -> Unit,
    ): Int {
        if (!manga.isLocal()) return chapters.size
        var failed = 0
        chapters.forEachIndexed { index, chapter ->
            onProgress(index / chapters.size.toFloat())
            try {
                val written = chapterEditor.convert(chapter.url, format) ?: return@forEachIndexed
                // First, so that if the app is stopped here the progress stays with the new file
                chapterRepository.updateUrl(chapter.id, written.url)
                putAway(manga, listOf(chapter))
                localSource.chapterOrders.replace(manga.url, listOf(fileName(chapter.url)), fileName(written.url))
                pageOrders.remove(chapter.url)
                if (written.order != null) pageOrders.set(written.url, written.order)
                if (written.joins.isNotEmpty()) pageOrders.setJoins(written.url, written.joins)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Can't convert ${chapter.url}" }
                failed++
            }
        }
        updateMangaFromRemote(manga, fetchChapters = true)
        return failed
    }

    /** Makes one chapter called [name] of several, which then go to the trash. The first one's pages come first. */
    suspend fun mergeChapters(
        manga: Manga,
        chapters: List<Chapter>,
        name: String,
        format: ChapterFormat,
        onProgress: (Float) -> Unit,
    ): Boolean {
        if (!manga.isLocal() || chapters.size < 2) return false
        val written = chapterEditor.merge(manga.url, chapters.map { it.url }, name, format) { page, total ->
            onProgress(page / total.toFloat())
        }
        val saved = trashLibrary.saveChapters(manga.id, chapters)
        val progress = mergeProgress(chapters.mapNotNull { saved[it.url] }, written.pageCounts)
        putAway(manga, chapters)
        removeFromLibrary(chapters.filter { !localSource.exists(it.url) })
        // One of the old chapters may have been in the way of the name
        val url = localSource.renameChapter(written.url, name.trim()) ?: written.url
        localSource.chapterOrders.replace(manga.url, chapters.map { fileName(it.url) }, fileName(url))
        trashLibrary.restore(
            mangaUrl = manga.url,
            title = manga.title,
            saved = null,
            chapters = listOf(progress.copy(url = url, pageOrder = written.order, pageJoins = written.joins)),
        )
        return true
    }

    /** What's in the way of the new files now that they're complete. */
    private suspend fun putAway(manga: Manga, chapters: List<Chapter>) {
        if (trashPreferences.isEnabled.get()) {
            trash.putChapters(manga, chapters, canUndo = false)
        } else {
            chapters.forEach { localSource.deleteChapter(it.url) }
        }
    }

    /** @param names the files of the chapters from first to last, or null for the usual order. */
    suspend fun setChapterOrder(manga: Manga, names: List<String>?) {
        if (!manga.isLocal()) return
        localSource.chapterOrders.set(manga.url, names)
        // Sorted by anything else, the new order wouldn't be seen
        if (names != null && manga.sorting != Manga.CHAPTER_SORTING_SOURCE) {
            mangaRepository.update(
                MangaUpdate(manga.id) {
                    chapterFlags = (manga.chapterFlags and Manga.CHAPTER_SORTING_MASK.inv()) or Manga.CHAPTER_SORTING_SOURCE
                },
            )
        }
        updateMangaFromRemote(manga, fetchChapters = true)
    }

    private fun fileName(chapterUrl: String) = chapterUrl.substringAfter('/')

    suspend fun renameChapter(manga: Manga, chapter: Chapter, newName: String): Boolean {
        if (!manga.isLocal()) return false
        val newUrl = localSource.renameChapter(chapter.url, newName) ?: return false
        // Moved first, so refreshing recognizes the chapter and keeps its reading progress
        chapterRepository.updateUrl(chapter.id, newUrl)
        pageOrders.move(chapter.url, newUrl)
        localSource.chapterOrders.replace(manga.url, listOf(fileName(chapter.url)), fileName(newUrl))
        updateMangaFromRemote(manga, fetchChapters = true)
        return true
    }

    suspend fun editDetails(manga: Manga, details: LocalMangaDetails): Boolean {
        if (!manga.isLocal()) return false
        val edited = manga.toSManga().apply {
            title = details.title.trim().ifEmpty { manga.title }
            author = details.author.trim()
            artist = details.artist.trim()
            description = details.description.trim()
            genre = details.genres.split(",").map(String::trim).filter(String::isNotEmpty).joinToString()
        }
        if (!localSource.saveMangaDetails(edited)) return false
        return mangaRepository.updateRemote(
            MangaRemoteUpdate(
                id = manga.id,
                title = edited.title,
                author = edited.author,
                artist = edited.artist,
                description = edited.description,
                genre = edited.getGenres(),
                status = manga.status,
                thumbnailUrl = manga.thumbnailUrl,
                updateStrategy = manga.updateStrategy,
                memo = manga.memo,
                initialized = true,
                coverLastModified = null,
            ),
        )
    }

    private suspend fun removeFromLibrary(chapters: List<Chapter>) {
        chapters.forEach { pageOrders.remove(it.url) }
        chapters.map { it.id }.chunked(500).forEach {
            chapterRepository.updateFromRemote(removedIds = it, added = emptyList(), updated = emptyList())
        }
    }
}

/** @param pageCounts how many pages each of the chapters has. */
internal fun mergeProgress(chapters: List<SavedChapter>, pageCounts: List<Int>): SavedChapter {
    val firstUnread = chapters.indexOfFirst { !it.read }
    return SavedChapter(
        url = "",
        read = firstUnread < 0,
        bookmark = chapters.any { it.bookmark },
        lastPageRead = if (firstUnread < 0) 0 else pageCounts.take(firstUnread).sum() + chapters[firstUnread].lastPageRead,
        fetchedAt = chapters.maxOfOrNull { it.fetchedAt } ?: 0,
        readAt = chapters.mapNotNull { it.readAt }.maxOrNull(),
        readDuration = chapters.sumOf { it.readDuration },
    )
}

data class LocalMangaDetails(
    val title: String,
    val author: String,
    val artist: String,
    val description: String,
    val genres: String,
)
