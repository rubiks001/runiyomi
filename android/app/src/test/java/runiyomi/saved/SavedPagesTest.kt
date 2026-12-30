package runiyomi.saved

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class SavedPagesTest {

    private fun page(name: String, folder: String = "", modifiedAt: Long = 0) =
        SavedPage(uri = "$folder/$name", name = name, folder = folder, size = 1, modifiedAt = modifiedAt)

    private val pages = listOf(
        page("Naruto - Chapter 10 - 1.png", "Naruto", modifiedAt = 5),
        page("Naruto - Chapter 2 - 1.png", "Naruto", modifiedAt = 1),
        page("Bleach - Chapter 1 - 3.jpg", "Bleach", modifiedAt = 3),
        page("Old page.png", modifiedAt = 9),
    )

    private fun List<SavedPageGroup>.names() = map { group -> group.title to group.pages.map { it.title } }

    @Test
    fun `by name puts chapter 2 before 10, and loose images last`() {
        pages.toGroups(SavedPagesSort.NAME, byManga = true).names() shouldBe listOf(
            "Bleach" to listOf("Bleach - Chapter 1 - 3"),
            "Naruto" to listOf("Naruto - Chapter 2 - 1", "Naruto - Chapter 10 - 1"),
            null to listOf("Old page"),
        )
    }

    @Test
    fun `by date the manga saved last comes first`() {
        pages.toGroups(SavedPagesSort.NEWEST, byManga = true).map { it.title } shouldBe
            listOf(null, "Naruto", "Bleach")
        pages.toGroups(SavedPagesSort.OLDEST, byManga = true).map { it.title } shouldBe
            listOf("Naruto", "Bleach", null)
    }

    @Test
    fun `without groups every image is in one list`() {
        pages.toGroups(SavedPagesSort.NEWEST, byManga = false).names() shouldBe listOf(
            null to listOf("Old page", "Naruto - Chapter 10 - 1", "Bleach - Chapter 1 - 3", "Naruto - Chapter 2 - 1"),
        )
    }

    @Test
    fun `searches names and manga, in any order of words`() {
        pages.toGroups(SavedPagesSort.NAME, byManga = true, query = "10 naruto").names() shouldBe
            listOf("Naruto" to listOf("Naruto - Chapter 10 - 1"))
        pages.toGroups(SavedPagesSort.NAME, byManga = true, query = "one piece") shouldBe emptyList()
        emptyList<SavedPage>().toGroups(SavedPagesSort.NAME, byManga = false) shouldBe emptyList()
    }

    @Test
    fun `a copy never takes the name of another image`() {
        freeTitle("Page", listOf("Other")) shouldBe "Page"
        freeTitle("Page", listOf("page", "Page (2)", "Page (4)")) shouldBe "Page (3)"
    }

    @Test
    fun `an edited image has another version`() {
        val page = page("a.png")
        (page.version == page.copy(size = 2).version) shouldBe false
        (page.version == page.copy(modifiedAt = 2).version) shouldBe false
        page("a.b.png").extension shouldBe "png"
        page("a.b.png").title shouldBe "a.b"
    }
}
