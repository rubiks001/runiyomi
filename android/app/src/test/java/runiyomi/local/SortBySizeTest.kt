package runiyomi.local

import eu.kanade.tachiyomi.ui.manga.bySize
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.service.getChapterSort
import tachiyomi.domain.manga.interactor.SetMangaChapterFlags
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.domain.storage.service.FolderShelfSort

class SortBySizeTest {

    private fun folder(title: String, size: Long, changed: Long = 0) =
        ShelfFolder(title, title, Manga.create(), total = 1, videos = 0, seen = 0, changed = changed, size = size)

    private val folders = listOf(folder("B", 5, 1), folder("A", 5, 2), folder("C", 90, 3), folder("D", 1, 4))

    private fun sorted(by: FolderShelfSort, isReversed: Boolean = false) =
        folders.sortedWith(FolderShelfViewModel.Order(by, isReversed).comparator()).joinToString("") { it.title }

    @Test
    fun `folders start with the largest, or with the smallest the other way around`() {
        sorted(FolderShelfSort.SIZE) shouldBe "CABD"
        // Those of the same size stay in the order of their names
        sorted(FolderShelfSort.SIZE, isReversed = true) shouldBe "DABC"
        sorted(FolderShelfSort.CHANGED) shouldBe "DCAB"
        sorted(FolderShelfSort.NAME) shouldBe "ABCD"
        sorted(FolderShelfSort.NAME, isReversed = true) shouldBe "DCBA"
    }

    @Test
    fun `what has no size comes last either way`() {
        val sizes = listOf(3L, null, 9L, 1L)
        sizes.sortedWith(bySize(largestFirst = true) { it }) shouldBe listOf(9L, 3L, 1L, null)
        sizes.sortedWith(bySize(largestFirst = false) { it }) shouldBe listOf(1L, 3L, 9L, null)
    }

    @Test
    fun `chapters start with the largest, and a second tap turns them around`() = runTest {
        val repository = mockk<MangaRepository>()
        val update = slot<MangaUpdate>()
        coEvery { repository.update(capture(update)) } returns true
        val setFlags = SetMangaChapterFlags(repository)
        val manga = Manga.create().copy(chapterFlags = Manga.CHAPTER_SORT_ASC)

        setFlags.awaitSetSortingModeOrFlipOrder(manga, Manga.CHAPTER_SORTING_SIZE)
        val first = manga.copy(chapterFlags = update.captured.chapterFlags!!)
        first.sorting shouldBe Manga.CHAPTER_SORTING_SIZE
        first.sortDescending() shouldBe true

        setFlags.awaitSetSortingModeOrFlipOrder(first, Manga.CHAPTER_SORTING_SIZE)
        val second = manga.copy(chapterFlags = update.captured.chapterFlags!!)
        second.sorting shouldBe Manga.CHAPTER_SORTING_SIZE
        second.sortDescending() shouldBe false

        // Nothing of it is left after choosing another order
        setFlags.awaitSetSortingModeOrFlipOrder(first, Manga.CHAPTER_SORTING_ALPHABET)
        update.captured.chapterFlags shouldBe (Manga.CHAPTER_SORTING_ALPHABET or Manga.CHAPTER_SORT_ASC)
    }

    @Test
    fun `reading goes on with the next chapter, not the next smaller one`() {
        val manga = Manga.create().copy(chapterFlags = Manga.CHAPTER_SORTING_SIZE)
        val chapters = (0L..3L).map { Chapter.create().copy(id = it, sourceOrder = it) }
        // The newest one is the first of a source
        chapters.shuffled().sortedWith(getChapterSort(manga, sortDescending = false)).map { it.id } shouldBe
            listOf(3L, 2L, 1L, 0L)
    }
}
