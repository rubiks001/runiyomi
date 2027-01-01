package runiyomi.reading

import dev.zacsweers.metro.Inject
import eu.kanade.domain.ui.UiPreferences
import runiyomi.player.isEpisode
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.history.repository.HistoryRepository
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Works out how long the rest of a manga takes, from how long the user took for chapters before. */
@Inject
class TimeLeft(
    private val historyRepository: HistoryRepository,
    private val uiPreferences: UiPreferences,
) {

    /** @return null if there is nothing left, or nothing to work it out from. */
    suspend fun find(mangaIds: List<Long>, chapters: List<Chapter>): Duration? {
        if (!uiPreferences.timeLeft.get() || chapters.all { it.read }) return null
        val spent = historyRepository.getHistoryByMangaIds(mangaIds).values.flatten()
            .associate { it.chapterId to it.readDuration.milliseconds }
        return estimateTimeLeft(chapters, spent) {
            val areEpisodes = chapters.first().isEpisode
            historyRepository.getRecentReadDurations(RECENT)
                .filter { (url, _) -> chapters.first().copy(url = url).isEpisode == areEpisodes }
                .map { (_, duration) -> duration.milliseconds }
        }
    }

    private companion object {
        const val RECENT = 200L
    }
}

/** Shorter ones were only marked as read or looked at, and for longer ones the phone was probably lying around. */
private val Plausible = 20.seconds..3.hours

private const val ENOUGH = 3

/**
 * @param spent by the ID of the chapter.
 * @param others how long other manga's chapters took, for one of which not enough was read yet.
 */
internal inline fun estimateTimeLeft(
    chapters: List<Chapter>,
    spent: Map<Long, Duration>,
    others: () -> List<Duration>,
): Duration? {
    val own = chapters.filter { it.read }.mapNotNull { spent[it.id] }.filter { it in Plausible }
    val pace = (if (own.size >= ENOUGH) own else others().filter { it in Plausible }.ifEmpty { own }).median() ?: return null
    return chapters
        // The same one from several groups is only read once
        .groupBy { if (it.isRecognizedNumber) it.chapterNumber else -it.id.toDouble() - 1 }
        .values
        .filter { versions -> versions.none { it.read } }
        .fold(Duration.ZERO) { sum, versions ->
            val done = versions.maxOf { spent[it.id] ?: Duration.ZERO }
            // Some of it is always left in one that wasn't finished
            sum + maxOf(pace - done, pace / 10)
        }
        .takeIf { it > Duration.ZERO }
}

/** One very long chapter doesn't change it, as it would an average. */
private fun List<Duration>.median(): Duration? = if (isEmpty()) null else sorted()[size / 2]

/** An estimate isn't exact to the minute. */
internal fun Duration.rounded(): Duration = when {
    this < 10.minutes -> maxOf(1.minutes, inWholeMinutes.minutes)
    this < 2.hours -> ((inWholeMinutes + 2) / 5 * 5).minutes
    this < 24.hours -> ((inWholeMinutes + 15) / 30 * 30).minutes
    else -> ((inWholeMinutes + 30) / 60).hours
}
