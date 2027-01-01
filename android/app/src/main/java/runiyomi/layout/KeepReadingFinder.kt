package runiyomi.layout

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.first
import runiyomi.combine.CombinedEntries
import tachiyomi.domain.history.interactor.GetNextChapters
import tachiyomi.domain.history.model.HistoryWithRelations
import tachiyomi.domain.history.repository.HistoryRepository

/** Looks up what the user read last, or the most recent manga that still has something to read. */
@Inject
@SingleIn(AppScope::class)
class KeepReadingFinder(
    private val historyRepository: HistoryRepository,
    private val getNextChapters: GetNextChapters,
    private val combinedEntries: CombinedEntries,
) {
    suspend fun find(): KeepReading? = historyRepository.getLastHistory()?.let { find(it) }
        ?: historyRepository.getHistory("").first()
            .distinctBy { it.mangaId }
            .take(LOOKBACK)
            .firstNotNullOfOrNull { find(it) }

    private suspend fun find(history: HistoryWithRelations): KeepReading? {
        val manga = combinedEntries.getMain(history.mangaId)
        if (!manga.favorite) return null
        val chapter = getNextChapters.await(history.mangaId, history.chapterId, onlyUnread = false)
            .firstOrNull { !it.read }
        return chapter?.let { KeepReading(manga, it) }
    }

    private companion object {
        const val LOOKBACK = 10
    }
}
