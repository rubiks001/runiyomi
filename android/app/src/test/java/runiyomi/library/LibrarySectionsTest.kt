package runiyomi.library

import eu.kanade.presentation.library.components.LibrarySection
import eu.kanade.presentation.library.components.sectionIndexAt
import eu.kanade.tachiyomi.ui.library.LibraryItem
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import org.junit.jupiter.api.Test
import tachiyomi.domain.category.model.Category

class LibrarySectionsTest {

    private val item = mockk<LibraryItem>()

    private fun section(id: Long, size: Int, collapsed: Boolean = false) =
        LibrarySection(Category(id, "$id", id, 0), List(size) { item }, collapsed)

    @Test
    fun `finds the category being looked at, counting one header each`() {
        val sections = listOf(section(0, 2), section(1, 3, collapsed = true), section(2, 1))
        // header, item, item | header | header, item
        listOf(0, 0, 0, 1, 2, 2, 2).forEachIndexed { index, expected ->
            sections.sectionIndexAt(index) shouldBe expected
        }
        emptyList<LibrarySection>().sectionIndexAt(0) shouldBe 0
    }
}
