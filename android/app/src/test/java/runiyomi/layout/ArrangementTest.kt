package runiyomi.layout

import androidx.compose.ui.graphics.luminance
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.comparables.shouldBeLessThanOrEqualTo
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class ArrangementTest {

    @Test
    fun `the book that is being read always shows its cover, and every shelf shows one`() {
        facingFront(count = 0, reading = null) shouldBe emptySet()
        facingFront(count = 1, reading = null) shouldBe setOf(0)
        facingFront(count = 30, reading = 17) shouldContain 17
        facingFront(count = 4, reading = 2) shouldBe setOf(2)
    }

    @Test
    fun `covers never stand side by side, and there are never long rows of spines only`() {
        (1..60).forEach { count ->
            listOf(null, 0, count / 2, count - 1).forEach { reading ->
                val front = facingFront(count, reading).sorted()
                front.zipWithNext { a, b -> b - a }.forEach {
                    it shouldBeGreaterThanOrEqualTo 2
                    it shouldBeLessThanOrEqualTo 9
                }
                front.all { it in 0 until count } shouldBe true
                (front.first() <= 9) shouldBe true
                (count - front.last() <= 9) shouldBe true
            }
        }
    }

    @Test
    fun `books are put on a board until it is full`() {
        fillBoards(listOf(40f, 40f, 40f), room = 80f) shouldBe listOf(0..1, 2..2)
        fillBoards(listOf(40f, 40f), room = 100f) shouldBe listOf(0..1)
        fillBoards(emptyList(), room = 100f) shouldBe emptyList()
        // One that is wider than the board gets one of its own
        fillBoards(listOf(40f, 200f, 40f), room = 100f) shouldBe listOf(0..0, 1..1, 2..2)
    }

    @Test
    fun `no book is lost or moved, whatever the widths are`() {
        val widths = List(200) { 30f + it * 37 % 90 }
        val boards = fillBoards(widths, room = 340f)
        boards.flatten() shouldBe widths.indices.toList()
        boards.all { board -> board.sumOf { widths[it].toDouble() } <= 340.0 } shouldBe true
    }

    @Test
    fun `a long series is a thick book, and a spine is never too thin or too thick`() {
        spineWidth(0) shouldBe 34
        (spineWidth(300) > spineWidth(20)) shouldBe true
        spineWidth(100_000) shouldBe 62
    }

    @Test
    fun `white can be read on the spine of any colour`() {
        (0 until 360 step 5).forEach { hue ->
            listOf(0f, 0.3f, 0.7f, 1f).forEach { saturation ->
                (0L..6L).forEach { id ->
                    val color = spineColor(CoverTone(hue.toFloat(), saturation), id)
                    // 4.5 to 1
                    (1.05f / (color.luminance() + 0.05f) >= 4.5f) shouldBe true
                }
            }
        }
        (1.05f / (spineColor(null, 3).luminance() + 0.05f) >= 4.5f) shouldBe true
    }

    @Test
    fun `every manga gets a tile, in its order and once`() {
        (0..80).forEach { count ->
            listOf(true, false).forEach { hasStage ->
                listOf(true, false).forEach { hasNews ->
                    val blocks = mosaicBlocks(count, hasStage, hasNews)
                    blocks.flatMap { it.start until it.start + it.shape.tiles } shouldBe (0 until count).toList()
                }
            }
        }
    }

    @Test
    fun `what was read last has the big tile, and the new chapters are next to it`() {
        mosaicBlocks(8, hasStage = true, hasNews = true).first().shape shouldBe MosaicShape.STAGE_WITH_NEWS
        mosaicBlocks(1, hasStage = true, hasNews = true).first().shape shouldBe MosaicShape.STAGE_ALONE
        mosaicBlocks(8, hasStage = true, hasNews = false).first().shape shouldBe MosaicShape.STAGE
        mosaicBlocks(2, hasStage = true, hasNews = false).first().shape shouldBe MosaicShape.PAIR
        mosaicBlocks(8, hasStage = false, hasNews = false).first().shape shouldBe MosaicShape.LEFT
    }

    @Test
    fun `numbers have two digits, as in a list of contents`() {
        twoDigits(0) shouldBe "00"
        twoDigits(4) shouldBe "04"
        twoDigits(12) shouldBe "12"
        twoDigits(1234) shouldBe "1234"
    }

    @Test
    fun `what is on top of the page isn't shown a second time below it`() {
        val order = featuredFirst(listOf("a", "b", "c", "d"), featured = 2)
        order shouldBe listOf(2, 0, 1, 3)
        featuredFirst(listOf("a", "b"), featured = null) shouldBe listOf(0, 1)
    }

    @Test
    fun `letters lead to the row a title is in, and rows back to their letter`() {
        // Two next to each other, with the third title on top of the page
        val rows = SectionRows(listOf(listOf(2), listOf(0, 1), listOf(3, 4), listOf(5)), hasFeatured = true)
        rows.count shouldBe 4
        rows.rowOf(3) shouldBe 2
        rows.rowOf(2) shouldBe 0
        rows.firstIn(2) shouldBe 3
        // The one on top is out of order, so the page begins with the first title
        rows.firstIn(0) shouldBe 0
        rows.firstIn(99) shouldBe 5
        SectionRows(emptyList(), hasFeatured = false).firstIn(0) shouldBe 0
    }
}
