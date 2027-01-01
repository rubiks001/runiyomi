package runiyomi.layout

import eu.kanade.domain.ui.UiPreferences
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.Manga
import kotlin.time.Instant

class SpotlightTest {

    private fun manga(id: Long, read: Long = 0, total: Long = 10, lastRead: Long? = null, fetched: Long? = null) =
        LibraryManga(
            manga = Manga.create().copy(id = id, favoriteAt = Instant.fromEpochSeconds(1000 - id)),
            categories = emptyList(),
            totalChapters = total,
            readCount = read,
            bookmarkCount = 0,
            latestUpload = null,
            chapterFetchedAt = fetched?.let(Instant::fromEpochSeconds),
            lastRead = lastRead?.let(Instant::fromEpochSeconds),
        )

    private fun pick(items: List<LibraryManga>) = pickForSpotlight(items) { it }
    private fun List<LibraryManga>.ids() = map { it.id }

    @Test
    fun `what was read last is first, and what is finished isn't there`() {
        val items = listOf(
            manga(1, read = 2, lastRead = 10),
            manga(2, read = 2, lastRead = 30),
            manga(3, read = 10, lastRead = 40),
            manga(4, read = 1, lastRead = 20),
        )
        pick(items).onStage.ids() shouldBe listOf(2L, 4L, 1L)
    }

    @Test
    fun `someone who hasn't read anything gets something to begin with`() {
        pick(listOf(manga(1), manga(2), manga(3, total = 0))).onStage.ids() shouldBe listOf(1L, 2L)
        pick(emptyList()).onStage.shouldBeEmpty()
    }

    @Test
    fun `each category has what was read in it, the last one first, without what is finished`() {
        val action = listOf(manga(1, read = 1, lastRead = 10), manga(2, lastRead = 30), manga(3, read = 10, lastRead = 40), manga(4))
        readingIn(action) { it }.ids() shouldBe listOf(2L, 1L)
        readingIn(listOf(manga(4), manga(5))) { it }.shouldBeEmpty()
        readingIn((1L..9L).map { manga(it, lastRead = it) }) { it }.ids() shouldBe listOf(9L, 8L, 7L, 6L, 5L)
    }

    @Test
    fun `a manga is started as soon as it was opened, not only when a chapter is finished`() {
        manga(1, lastRead = 10).isBegun shouldBe true
        manga(1, read = 1).isBegun shouldBe true
        manga(1).isBegun shouldBe false
    }

    @Test
    fun `new chapters are those after it was read or added`() {
        manga(1, read = 1, lastRead = 2000, fetched = 3000).hasNewChapters shouldBe true
        manga(1, read = 1, lastRead = 2000, fetched = 1500).hasNewChapters shouldBe false
        manga(1, read = 10, lastRead = 2000, fetched = 3000).hasNewChapters shouldBe false
        // It was added at 999 seconds, and its chapters came right after
        manga(1, fetched = 1030).hasNewChapters shouldBe false
        manga(1, fetched = 90_000).hasNewChapters shouldBe true
        manga(1).hasNewChapters shouldBe false
    }

    @Test
    fun `a manga in two categories is there once`() {
        pick(listOf(manga(1, read = 1, lastRead = 5), manga(1, read = 1, lastRead = 5))).onStage.ids() shouldBe listOf(1L)
    }

    @Test
    fun `the rows have what came since it was read and what wasn't started, without what is on the stage`() {
        val onStage = (1L..5L).map { manga(it, read = 1, lastRead = 100 + it, fetched = 500) }
        val items = onStage + listOf(
            manga(6, read = 3, lastRead = 50, fetched = 60),
            manga(7, read = 3, lastRead = 50, fetched = 40),
            manga(8, read = 3, lastRead = 50, fetched = 70),
            manga(9),
            manga(10),
        )
        val picks = pick(items)
        picks.onStage.ids() shouldBe listOf(5L, 4L, 3L, 2L, 1L)
        picks.news.ids() shouldBe listOf(8L, 6L)
        picks.notStarted.ids() shouldBe listOf(9L, 10L)
    }

    @Test
    fun `a small library has no rows, as they would only repeat it`() {
        val picks = pick((1L..8L).map { manga(it) })
        picks.news.shouldBeEmpty()
        picks.notStarted.shouldBeEmpty()
    }

    @Test
    fun `new users start with something else than Classic`() {
        val preferences = UiPreferences(InMemoryPreferenceStore())
        preferences.appLayout.get() shouldBe AppLayout.SPOTLIGHT
        // Shown first where a layout is chosen, with the familiar one next to it
        AppLayout.entries.take(2) shouldBe listOf(AppLayout.DEFAULT, AppLayout.CLASSIC)
    }

    @Test
    fun `a yellow cover is amber at night and other colours stay`() {
        CoverTone(52f, 0.8f).atNight().hue shouldBe 38f
        CoverTone(80f, 0.8f).atNight().hue shouldBe 80f
        listOf(0f, 30f, 120f, 200f, 300f).forEach { CoverTone(it, 0.5f).atNight() shouldBe CoverTone(it, 0.5f) }
    }
}
