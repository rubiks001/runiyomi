package runiyomi.trash

import dev.zacsweers.metro.Inject
import mihon.domain.source.interactor.UpdateMangaFromRemote
import runiyomi.pages.PageOrders
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.history.model.HistoryUpdate
import tachiyomi.domain.history.repository.HistoryRepository
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.source.local.LocalSource
import kotlin.time.Instant

/** Remembers what the library knows about deleted manga and chapters, and puts it back. */
@Inject
class TrashLibrary(
    private val mangaRepository: MangaRepository,
    private val chapterRepository: ChapterRepository,
    private val historyRepository: HistoryRepository,
    private val getCategories: GetCategories,
    private val networkToLocalManga: NetworkToLocalManga,
    private val updateMangaFromRemote: UpdateMangaFromRemote,
    private val pageOrders: PageOrders,
) {

    suspend fun save(manga: Manga) = SavedManga(
        favoriteAt = manga.favoriteAt?.toEpochMilliseconds(),
        categories = getCategories.await(manga.id).map { it.id }.filter { it > 0 },
        viewerFlags = manga.viewerFlags,
        chapterFlags = manga.chapterFlags,
        notes = manga.notes,
    )

    /** @return the progress of [chapters], or of all of the manga's, by their url. */
    suspend fun saveChapters(mangaId: Long, chapters: List<Chapter>? = null): Map<String, SavedChapter> {
        val history = historyRepository.getHistoryByMangaId(mangaId).associateBy { it.chapterId }
        return (chapters ?: chapterRepository.getChapterByMangaId(mangaId)).associate { chapter ->
            chapter.url to SavedChapter(
                url = chapter.url,
                read = chapter.read,
                bookmark = chapter.bookmark,
                lastPageRead = chapter.lastPageRead,
                fetchedAt = chapter.dateFetch.toEpochMilliseconds(),
                readAt = history[chapter.id]?.readAt?.toEpochMilliseconds(),
                readDuration = history[chapter.id]?.readDuration ?: 0,
                pageOrder = pageOrders.get(chapter.url),
                pageJoins = pageOrders.getJoins(chapter.url),
            )
        }
    }

    /**
     * Has the library find the restored files, and gives them back their progress.
     *
     * @param saved null if only chapters were restored.
     * @param chapters with the urls they have now.
     */
    suspend fun restore(mangaUrl: String, title: String, saved: SavedManga?, chapters: List<SavedChapter>) {
        var manga = mangaRepository.getMangaByUrlAndSourceId(mangaUrl, LocalSource.ID)
        if (manga == null) {
            // Cleaned up since then. The local source finds its chapters as soon as it's opened.
            if (saved == null) return
            manga = networkToLocalManga(Manga.create().copy(url = mangaUrl, title = title, source = LocalSource.ID))
        }
        if (saved != null) {
            mangaRepository.update(
                MangaUpdate(manga.id) {
                    if (!manga.favorite && saved.favoriteAt != null) {
                        favoriteAt = Instant.fromEpochMilliseconds(saved.favoriteAt)
                    }
                    viewerFlags = saved.viewerFlags
                    chapterFlags = saved.chapterFlags
                    notes = saved.notes
                },
            )
            val existing = getCategories.await().mapTo(mutableSetOf()) { it.id }
            mangaRepository.setMangaCategories(manga.id, saved.categories.filter { it in existing })
        }

        updateMangaFromRemote(manga, fetchDetails = saved != null, fetchChapters = true).getOrThrow()

        val ids = chapterRepository.getChapterByMangaId(manga.id).associate { it.url to it.id }
        chapterRepository.updateAll(
            chapters.mapNotNull { chapter ->
                ChapterUpdate(ids[chapter.url] ?: return@mapNotNull null) {
                    read = chapter.read
                    bookmark = chapter.bookmark
                    lastPageRead = chapter.lastPageRead
                    dateFetch = Instant.fromEpochMilliseconds(chapter.fetchedAt)
                }
            },
        )
        chapters.forEach { chapter ->
            val id = ids[chapter.url] ?: return@forEach
            if (chapter.readAt != null) {
                historyRepository.upsertHistory(
                    HistoryUpdate(id, Instant.fromEpochMilliseconds(chapter.readAt), chapter.readDuration),
                )
            }
            if (chapter.pageOrder != null) pageOrders.set(chapter.url, chapter.pageOrder)
            if (chapter.pageJoins.isNotEmpty()) pageOrders.setJoins(chapter.url, chapter.pageJoins)
        }
    }
}
