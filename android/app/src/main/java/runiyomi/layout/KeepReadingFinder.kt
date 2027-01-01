package runiyomi.layout

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import logcat.LogPriority
import runiyomi.combine.CombinedEntries
import runiyomi.reading.whereStopped
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.service.getChapterSort
import tachiyomi.domain.history.repository.HistoryRepository
import tachiyomi.domain.manga.model.Manga
import tachiyomi.source.local.io.LocalSourceFileSystem
import tachiyomi.source.local.isLocal

/** Looks up where the user stopped, see [whereStopped]. */
@Inject
@SingleIn(AppScope::class)
class KeepReadingFinder(
    private val historyRepository: HistoryRepository,
    private val combinedEntries: CombinedEntries,
    private val fileSystem: LocalSourceFileSystem,
) {
    /** The last thing that was opened at all, in whatever category and even if it's finished or not in the library. */
    suspend fun find(): KeepReading? = historyRepository.getLastHistory()?.let { find(it.mangaId, it.chapterId) }
        // Its files were deleted
        ?: historyRepository.getHistory("").first().take(LOOKBACK).firstNotNullOfOrNull { find(it.mangaId, it.chapterId) }

    /** @return null if nothing of [mangaId] was opened yet. */
    suspend fun find(mangaId: Long): KeepReading? = quietly {
        val members = combinedEntries.getMembers(mangaId).map { it.id }
        historyRepository.getLastOpenedChapterId(members).first()?.let { find(mangaId, it) }
    }

    private suspend fun find(mangaId: Long, lastOpened: Long): KeepReading? = quietly {
        val entry = combinedEntries.await(mangaId, applyScanlatorFilter = true, keepChapterId = lastOpened)
        if (entry.main.isGone()) return@quietly null
        entry.chapters.sortedWith(getChapterSort(entry.main, sortDescending = false)).whereStopped(lastOpened)?.let { KeepReading(entry.main, it) }
    }

    private fun Manga.isGone() = !favorite && isLocal() && fileSystem.getMangaDirectory(url) == null

    /** A manga can be taken out of the database at any time. */
    private inline fun <T> quietly(block: () -> T?): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logcat(LogPriority.ERROR, e)
        null
    }

    private companion object {
        const val LOOKBACK = 10
    }
}
