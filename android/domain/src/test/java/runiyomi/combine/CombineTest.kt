package runiyomi.combine

import android.content.Context
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import java.io.File

class CombineTest {

    @TempDir
    lateinit var folder: File

    private var nextId = 1L

    /** The chapters of one source, newest first like sources list them. */
    private fun source(mangaId: Long, vararg numbers: Double) = numbers.mapIndexed { index, number ->
        val id = nextId++
        Chapter.create().copy(id = id, mangaId = mangaId, sourceOrder = index.toLong(), chapterNumber = number, name = "$mangaId/$number")
    }

    private fun CombinedChapters.names() = chapters.map { it.name }

    @Test
    fun `each chapter comes from the first source that has it`() {
        val a = source(1, 3.0, 1.0)
        val b = source(2, 4.0, 3.0, 2.0, 1.0)

        val combined = combineChapters(listOf(a, b))

        combined.names() shouldContainExactly listOf("2/4.0", "1/3.0", "2/2.0", "1/1.0")
        combined.chapters.map { it.sourceOrder } shouldContainExactly listOf(0, 1, 2, 3)
        combined.copies.mapValues { (_, copies) -> copies.map { it.id } } shouldBe
            mapOf(a[0].id to listOf(b[1].id), a[1].id to listOf(b[3].id))
        combineChapters(listOf(b, a)).names() shouldContainExactly listOf("2/4.0", "2/3.0", "2/2.0", "2/1.0")
    }

    @Test
    fun `every copy is shown when the user wants that`() {
        val combined = combineChapters(listOf(source(1, 2.0, 1.0), source(2, 2.0)), eachOnce = false)

        combined.names() shouldContainExactly listOf("1/2.0", "2/2.0", "1/1.0")
        combined.copies shouldBe emptyMap()
    }

    @Test
    fun `a chapter is read if any copy is, and marking it unread reaches all of them`() {
        val a = source(1, 2.0, 1.0)
        val b = source(2, 2.0).map { it.copy(read = true, bookmark = true) }

        val combined = combineChapters(listOf(a, b))

        combined.chapters.map { it.read } shouldContainExactly listOf(true, false)
        combined.chapters.map { it.bookmark } shouldContainExactly listOf(true, false)
        combined.withCopies(combined.chapters.take(1)).map { it.id } shouldContainExactly listOf(a[0].id, b[0].id)
    }

    @Test
    fun `one source keeps chapters with the same number, such as from different groups`() {
        val combined = combineChapters(listOf(source(1, 2.0, 2.0, 1.0), source(2, 2.0, 1.0)))

        combined.names() shouldContainExactly listOf("1/2.0", "1/2.0", "1/1.0")
        combined.copies.size shouldBe 3
    }

    @Test
    fun `chapters without a number stay after the chapter they follow`() {
        val a = source(1, 2.0, -1.0, 1.0, -1.0)
        val b = source(2, 3.0, 1.0)

        val combined = combineChapters(listOf(a, b))

        combined.names() shouldContainExactly listOf("2/3.0", "1/2.0", "1/-1.0", "1/1.0", "1/-1.0")
        combined.chapters[2].id shouldBe a[1].id
    }

    @Test
    fun `an opened chapter stays in the list even if another source is preferred`() {
        val a = source(1, 2.0, 1.0)
        val b = source(2, 2.0, 1.0)

        val combined = combineChapters(listOf(a, b), keepId = b[0].id)

        combined.names() shouldContainExactly listOf("2/2.0", "1/1.0")
        combined.copies.getValue(b[0].id).single().id shouldBe a[0].id
    }

    @Test
    fun `progress is passed on before manga are taken apart`() {
        val a = source(1, 2.0, 1.0)
        val b = listOf(source(2, 2.0).single().copy(read = true))
        val manga = Manga.create()

        val updates = getMissingProgress(MangaEntry(manga, listOf(manga, manga.copy(id = 5)), combineChapters(listOf(a, b))))

        updates.map { it.id } shouldContainExactly listOf(a[0].id, b[0].id)
        updates.map { it.read } shouldContainExactly listOf(true, true)
        updates.map { it.bookmark } shouldContainExactly listOf(null, null)
    }

    private fun store() = CombinedManga(mockk<Context> { every { filesDir } returns folder })

    private val a = MangaKey(1, "a")
    private val b = MangaKey(2, "b")
    private val c = MangaKey(3, "c")
    private val d = MangaKey(4, "d")

    @Test
    fun `combined manga are remembered`() {
        store().add(CombinedGroup(listOf(a, b), main = b))

        store().run {
            find(a) shouldBe CombinedGroup(listOf(a, b), main = b)
            find(c) shouldBe null
        }
    }

    @Test
    fun `a manga is only in one group, and one alone is none`() {
        val store = store()
        store.add(CombinedGroup(listOf(a, b)))
        store.add(CombinedGroup(listOf(c, d)))

        store.add(CombinedGroup(listOf(b, c, d)))

        store.groups.value shouldContainExactly listOf(CombinedGroup(listOf(b, c, d)))
        store.remove(listOf(b))
        store.groups.value shouldContainExactly listOf(CombinedGroup(listOf(c, d)))
        store.remove(listOf(d))
        store.groups.value.shouldBeEmpty()
        store().groups.value.shouldBeEmpty()
    }

    @Test
    fun `a manga that moved to another source keeps its place`() {
        val store = store()
        store.add(CombinedGroup(listOf(a, b), main = a))

        store.replace(a, c)
        store.groups.value shouldContainExactly listOf(CombinedGroup(listOf(c, b), main = c))

        // Already there
        store.replace(c, b)
        store.groups.value.shouldBeEmpty()

        // Was in another group
        store.add(CombinedGroup(listOf(a, b)))
        store.add(CombinedGroup(listOf(c, d, MangaKey(5, "e"))))
        store.replace(a, c)
        store.groups.value shouldContainExactly listOf(
            CombinedGroup(listOf(c, b)),
            CombinedGroup(listOf(d, MangaKey(5, "e"))),
        )
    }

    @Test
    fun `a damaged file doesn't stop the app`() {
        File(folder, "combined-manga.json").writeText("[{")
        store().groups.value.shouldBeEmpty()
    }
}
