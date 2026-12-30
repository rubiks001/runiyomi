package runiyomi.pages

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class PageArrangerTest {

    private val pages = listOf(
        PageArranger.Info("10.png", lastModified = 1, size = 30),
        PageArranger.Info("2.png", lastModified = 3, size = 10),
        PageArranger.Info("1.png", lastModified = 2, size = 10),
    )

    private fun PageArranger.names(pages: List<PageArranger.Info> = this@PageArrangerTest.pages) =
        arrange(pages) { it }.map { it.name.removeSuffix(".png") }

    @Test
    fun `pages go 1, 2, 10 unless changed`() {
        PageArranger().names() shouldBe listOf("1", "2", "10")
    }

    @Test
    fun `other orders fall back to the name`() {
        PageArranger(PageOrder.DATE).names() shouldBe listOf("10", "1", "2")
        PageArranger(PageOrder.SIZE).names() shouldBe listOf("1", "2", "10")
        PageArranger(PageOrder.NAME, isReversed = true).names() shouldBe listOf("10", "2", "1")
    }

    @Test
    fun `the user's own order wins`() {
        val own = listOf("2.png", "10.png", "1.png")
        PageArranger(PageOrder.DATE, isReversed = true, ownOrder = own).names() shouldBe listOf("2", "10", "1")
    }

    @Test
    fun `new pages follow the one before them and deleted ones are left out`() {
        val now = listOf("0", "1", "2", "3", "4", "10").map { PageArranger.Info("$it.png") }
        val own = listOf("10.png", "gone.png", "2.png", "1.png")
        PageArranger(ownOrder = own).names(now) shouldBe listOf("0", "10", "2", "3", "4", "1")
    }
}
