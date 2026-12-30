package runiyomi.local

import dev.zacsweers.metro.Inject
import eu.kanade.domain.manga.interactor.UpdateManga
import eu.kanade.domain.manga.model.toSManga
import mihon.domain.source.interactor.UpdateMangaFromRemote
import runiyomi.pages.PageOrders
import runiyomi.trash.Trash
import runiyomi.trash.TrashPreferences
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaRemoteUpdate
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
    private val trashPreferences: TrashPreferences,
) {

    /** @return the number of chapters that couldn't be deleted. */
    suspend fun deleteChapters(manga: Manga, chapters: List<Chapter>): Int {
        if (!manga.isLocal()) return chapters.size
        val own = chapters.filter { it.mangaId == manga.id }
        val deleted = if (trashPreferences.isEnabled.get()) {
            trash.putChapters(manga, own)
        } else {
            own.filter { localSource.deleteChapter(it.url) }
        }
        removeFromLibrary(deleted)
        return chapters.size - deleted.size
    }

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

    /** @param name the page's file in the chapter's folder. */
    suspend fun deletePage(manga: Manga, chapterUrl: String, name: String): Boolean {
        if (!manga.isLocal()) return false
        return if (trashPreferences.isEnabled.get()) {
            trash.putPage(manga, chapterUrl, name)
        } else {
            localSource.deletePage(chapterUrl, name)
        }
    }

    suspend fun renameChapter(manga: Manga, chapter: Chapter, newName: String): Boolean {
        if (!manga.isLocal()) return false
        val newUrl = localSource.renameChapter(chapter.url, newName) ?: return false
        // Moved first, so refreshing recognizes the chapter and keeps its reading progress
        chapterRepository.updateUrl(chapter.id, newUrl)
        pageOrders.move(chapter.url, newUrl)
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
        chapters.forEach { pageOrders.set(it.url, null) }
        chapters.map { it.id }.chunked(500).forEach {
            chapterRepository.updateFromRemote(removedIds = it, added = emptyList(), updated = emptyList())
        }
    }
}

data class LocalMangaDetails(
    val title: String,
    val author: String,
    val artist: String,
    val description: String,
    val genres: String,
)
