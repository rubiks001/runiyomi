package runiyomi.layout

import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import runiyomi.combine.CombinedChapters
import runiyomi.combine.CombinedEntries
import runiyomi.combine.MangaEntry
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.history.model.HistoryWithRelations
import tachiyomi.domain.history.repository.HistoryRepository
import tachiyomi.domain.manga.model.Manga
import tachiyomi.source.local.io.LocalSourceFileSystem
import kotlin.time.Instant

class KeepReadingFinderTest {

    private val history = mockk<HistoryRepository>()
    private val entries = mockk<CombinedEntries>()
    private val files = mockk<LocalSourceFileSystem>()
    private val finder = KeepReadingFinder(history, entries, files)

    /** A manga with chapters 101 to 110 for the id 1, and the [read] of them finished. */
    private fun manga(id: Long, vararg read: Int, inLibrary: Boolean = true, source: Long = 5) {
        val manga = Manga.create().copy(id = id, source = source, url = "$id", favoriteAt = Instant.fromEpochSeconds(1).takeIf { inLibrary })
        val chapters = (1..10).map { Chapter.create().copy(id = id * 100 + it, mangaId = id, sourceOrder = 10L - it, chapterNumber = it.toDouble(), read = it in read) }
        coEvery { entries.getMembers(id) } returns listOf(manga)
        coEvery { entries.await(id, any(), any()) } returns MangaEntry(manga, listOf(manga), CombinedChapters(chapters, emptyMap()))
    }

    /** The newest first. The manga of a chapter is its number without the last two digits. */
    private fun opened(vararg chapters: Long) {
        chapters.groupBy { it / 100 }.forEach { (manga, its) ->
            every { history.getLastOpenedChapterId(listOf(manga)) } returns flowOf(its.first())
        }
        val last = chapters.distinctBy { it / 100 }.map { chapter ->
            mockk<HistoryWithRelations> {
                every { mangaId } returns chapter / 100
                every { chapterId } returns chapter
            }
        }
        coEvery { history.getLastHistory() } returns last.firstOrNull()
        every { history.getHistory("") } returns flowOf(last)
    }

    @Test
    fun `the button has the last thing that was opened`() = runTest {
        manga(1, 1, 2)
        manga(2)
        opened(207, 103)
        finder.find()?.chapter?.id shouldBe 207L
    }

    @Test
    fun `it stays when that is finished or not in the library`() = runTest {
        manga(1, 10)
        manga(2)
        opened(110, 203)
        finder.find()?.chapter?.id shouldBe 110L

        manga(3, inLibrary = false)
        opened(304, 203)
        finder.find()?.chapter?.id shouldBe 304L
    }

    @Test
    fun `it goes on to the one before when the files were deleted`() = runTest {
        every { files.getMangaDirectory("3") } returns null
        manga(3, inLibrary = false, source = 0)
        manga(2)
        opened(304, 203)
        finder.find()?.chapter?.id shouldBe 203L
    }

    @Test
    fun `every manga goes on where it was stopped`() = runTest {
        manga(1)
        manga(2, 1)
        manga(4)
        opened(207, 105, 103, 202)
        every { history.getLastOpenedChapterId(listOf(4L)) } returns flowOf(null)
        finder.find(1)?.chapter?.id shouldBe 105L
        finder.find(2)?.chapter?.id shouldBe 207L
        // Never opened
        finder.find(4) shouldBe null
    }
}
