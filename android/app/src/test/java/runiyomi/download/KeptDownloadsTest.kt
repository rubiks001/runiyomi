package runiyomi.download

import eu.kanade.domain.chapter.interactor.SyncChaptersWithSource
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SChapter
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import java.time.Duration
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.function.ThrowingSupplier
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.domain.chapter.interactor.ShouldUpdateDbChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterRemoteUpdate
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.model.Manga

/** What someone downloaded stays theirs, whatever a source does to its list. */
class KeptDownloadsTest {

    private fun chapter(id: Long, name: String, url: String = "/$id", by: String? = null, order: Long = 0, number: Double = -1.0) =
        Chapter.create().copy(id = id, mangaId = 1, name = name, url = url, scanlator = by, sourceOrder = order, chapterNumber = number)

    // The same chapter at another address

    @Test
    fun `a chapter is known again by its name, or else by its number`() {
        val one = chapter(1, "Chapter 1", number = 1.0)
        val two = chapter(2, "Chapter 2", number = 2.0)
        val newOne = chapter(-1, "chapter 1 ", "/new/1", number = 1.0)
        val newTwo = chapter(-1, "Ch. 2: The sea", "/new/2", number = 2.0)
        listedAgain(listOf(one, two), listOf(newOne, newTwo)) shouldBe mapOf(one to newOne, two to newTwo)
    }

    @Test
    fun `it isn't the same one from another group, or when two could be it`() {
        val one = chapter(1, "Chapter 1", by = "A", number = 1.0)
        listedAgain(listOf(one), listOf(chapter(-1, "Chapter 1", "/b", by = "B", number = 1.0))).shouldBeEmpty()
        listedAgain(listOf(one), listOf(chapter(-1, "x", "/b", by = "A", number = 1.0), chapter(-1, "y", "/c", by = "A", number = 1.0))).shouldBeEmpty()
    }

    // Its place

    private fun place(listed: List<Int>, kept: Set<Int>, before: List<Int>, moved: Map<Int, Int> = emptyMap()): List<String> {
        val old = before.mapIndexed { i, n -> chapter(n.toLong(), "$n", order = i.toLong()) }
        val all = withKept(listed.map { chapter(-1, "$it", "/$it") }, old.filter { it.id.toInt() in kept }, old, moved.entries.associate { (a, b) -> "/$a" to "/$b" })
        if (kept.isNotEmpty()) all.map { it.sourceOrder } shouldContainExactly all.indices.map { it.toLong() }
        return all.map { it.name }
    }

    @Test
    fun `a kept chapter stays where it stood`() {
        place(listOf(5, 4, 3, 1), setOf(2), listOf(3, 2, 1)) shouldContainExactly listOf("5", "4", "3", "2", "1")
        place(listOf(5, 4, 2, 1), setOf(3), listOf(3, 2, 1)) shouldContainExactly listOf("5", "4", "3", "2", "1")
        place(listOf(4), setOf(3, 2, 1), listOf(4, 3, 2, 1)) shouldContainExactly listOf("4", "3", "2", "1")
        place(listOf(9), setOf(2, 1), listOf(2, 1)) shouldContainExactly listOf("9", "2", "1")
    }

    @Test
    fun `also next to one that moved`() {
        place(listOf(3, 20), setOf(1), listOf(3, 2, 1), mapOf(2 to 20)) shouldContainExactly listOf("3", "20", "1")
    }

    // Those that were lost before

    private val provider = DownloadProvider(mockk(relaxed = true), mockk(relaxed = true), LibraryPreferences(InMemoryPreferenceStore()).apply { enableChapterNameHash.set(true) })
    private fun nameOf(it: Chapter) = provider.getChapterDirName(it.name, it.scanlator, it.url)
    private fun lost(names: Set<String>, chapters: List<Chapter>) = lostDownloads(
        names,
        chapters,
        valid = { provider.getValidChapterDirNames(it.name, it.scanlator, it.url) },
        plain = { provider.getChapterDirName(it.name, it.scanlator, it.url, enableChapterNameHash = false) },
    )

    @Test
    fun `a download under an old address is found again`() {
        val now = chapter(1, "Chapter 1", "/new/1", by = "A")
        val other = chapter(2, "Chapter 2", "/new/2")
        val old = nameOf(now.copy(url = "/old/1")) + ".cbz"
        lost(setOf(old, nameOf(other)), listOf(now, other)) shouldBe mapOf(old to now)
    }

    @Test
    fun `a download that belongs to a chapter, or could belong to two, is left alone`() {
        val one = chapter(1, "Extra", "/a")
        val two = chapter(2, "Extra", "/b")
        lost(setOf(nameOf(one)), listOf(one, two)).shouldBeEmpty()
        lost(setOf(nameOf(one.copy(url = "/old"))), listOf(one, two)).shouldBeEmpty()
        lost(setOf("Extra_tmp", "Something else"), listOf(one)).shouldBeEmpty()
    }

    @Test
    fun `a download that could belong to a chapter that has its own is left alone`() {
        // Two seasons, each with a first chapter
        val first = chapter(1, "Chapter 1", "/a")
        val second = chapter(2, "Chapter 1", "/b")
        lost(setOf(nameOf(first), nameOf(first.copy(url = "/old"))), listOf(first, second)).shouldBeEmpty()
    }

    @Test
    fun `a long list that changed all its addresses takes no time`() {
        val before = (1L..3000L).map { chapter(it, "Chapter $it", order = it) }
        val listed = (1L..3000L).map { chapter(-1, "Part $it", "/new/$it", order = it) }
        val all = assertTimeoutPreemptively(Duration.ofSeconds(10), ThrowingSupplier { withKept(listed, before, before, emptyMap()) })
        all.size shouldBe 6000
        all.filter { it.id > 0 }.map { it.id } shouldBe (1L..3000L).toList()
    }

    // A source that changes its list

    private val manga = Manga.create().copy(id = 1, title = "Manga", source = 9)
    private val removed = slot<List<Long>>()
    private val added = slot<List<Chapter>>()
    private val updated = slot<List<ChapterRemoteUpdate>>()
    private val downloads = mockk<DownloadManager>(relaxed = true) { every { getQueuedDownloadOrNull(any()) } returns null }

    private suspend fun sync(db: List<Chapter>, downloaded: Set<Long>, vararg listed: Pair<String, String>, renames: Boolean = true, marks: Boolean = true): List<Chapter> {
        val chapters = mockk<ChapterRepository> {
            coEvery { getChapterByMangaId(1) } returns db
            coEvery { updateFromRemote(capture(removed), capture(added), capture(updated)) } answers { secondArg() }
        }
        val files = mockk<DownloadProvider>(relaxed = true) {
            coEvery { findChapterDirNames(any(), any(), any()) } answers { firstArg<List<Chapter>>().filter { it.id in downloaded }.associate { it.id to if (marks) it.name + it.url else it.name } }
            every { getValidChapterDirNames(any(), any(), any()) } answers { listOf(firstArg<String>() + if (marks) thirdArg<String>() else "") }
        }
        coEvery { downloads.renameChapter(any(), any(), any(), any()) } returns renames
        val source = mockk<Source> { every { id } returns 9 }
        return SyncChaptersWithSource(
            downloads, files, chapters, ShouldUpdateDbChapter(), mockk(relaxed = true), mockk { coEvery { await(any()) } returns emptySet() },
            LibraryPreferences(InMemoryPreferenceStore()), mockk { every { missing(any()) } returns null },
        ).await(listed.map { (name, url) -> SChapter.create().apply { this.name = name; this.url = url } }, manga, source)
    }

    @Test
    fun `a downloaded chapter stays when the source no longer lists it`() = runTest {
        sync(listOf(chapter(1, "Chapter 1", number = 1.0), chapter(2, "Chapter 2", number = 2.0), chapter(3, "Chapter 3", number = 3.0)), setOf(1), "Chapter 3" to "/3")
        removed.captured shouldContainExactly listOf(2L)
    }

    @Test
    fun `its download moves along when its address changes, with how far it was read`() = runTest {
        val old = chapter(1, "Chapter 1", number = 1.0).copy(lastPageRead = 7, bookmark = true)
        sync(listOf(old), setOf(1), "Chapter 1" to "/new/1").shouldBeEmpty()
        removed.captured shouldContainExactly listOf(1L)
        added.captured.single().let { listOf(it.url, it.lastPageRead, it.bookmark) } shouldBe listOf("/new/1", 7, true)
        coVerify { downloads.renameChapter(any(), manga, old, match { it.url == "/new/1" }) }
    }

    @Test
    fun `it stays as it was when the file can't be moved`() = runTest {
        sync(listOf(chapter(1, "Chapter 1", number = 1.0)), setOf(1), "Chapter 1" to "/new/1", renames = false)
        removed.captured.shouldBeEmpty()
    }

    @Test
    fun `one without a download still goes, as it can't be read any more`() = runTest {
        sync(listOf(chapter(1, "Chapter 1", number = 1.0), chapter(2, "Chapter 2", number = 2.0)), emptySet(), "Chapter 2" to "/2")
        removed.captured shouldContainExactly listOf(1L)
    }

    @Test
    fun `one that shares its file with a chapter that's still listed goes too`() = runTest {
        // By two groups, but without their names, so the app can't tell which of them moved
        sync(listOf(chapter(1, "Chapter 1", "/a"), chapter(2, "Chapter 1", "/b")), setOf(1, 2), "Chapter 1" to "/c", marks = false)
        removed.captured shouldContainExactly listOf(1L, 2L)
    }
}
