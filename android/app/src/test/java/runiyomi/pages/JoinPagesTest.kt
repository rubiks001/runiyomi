package runiyomi.pages

import android.content.Context
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import runiyomi.video.PageVideo
import java.io.File

class JoinPagesTest {

    @TempDir
    lateinit var folder: File

    private fun plan(layout: JoinLayout, vararg sizes: Pair<Int, Int>, maxPixels: Long = 1_000_000_000, maxSide: Int = 65_500) =
        JoinPlan.of(sizes.toList(), layout, maxPixels, maxSide)

    @Test
    fun `pages on top of each other get the same width`() {
        plan(JoinLayout.STACKED, 100 to 200, 50 to 50) shouldBe JoinPlan(
            width = 100,
            height = 300,
            places = listOf(JoinPlan.Place(0, 0, 100, 200), JoinPlan.Place(0, 200, 100, 300)),
        )
    }

    @Test
    fun `pages next to each other get the same height`() {
        val left = JoinPlan.Place(0, 0, 100, 200)
        plan(JoinLayout.LEFT_FIRST, 100 to 200, 50 to 100) shouldBe
            JoinPlan(200, 200, listOf(left, JoinPlan.Place(100, 0, 200, 200)))
        plan(JoinLayout.RIGHT_FIRST, 100 to 200, 100 to 100) shouldBe
            JoinPlan(300, 200, listOf(JoinPlan.Place(200, 0, 300, 200), JoinPlan.Place(0, 0, 200, 200)))
    }

    @Test
    fun `large images are made smaller without a gap`() {
        JoinLayout.entries.forEach { layout ->
            listOf(
                plan(layout, 1013 to 1511, 997 to 1499, 1009 to 1531, maxPixels = 700_000),
                plan(layout, 1013 to 1511, 997 to 1499, 1009 to 1531, maxSide = 1111),
            ).forEach { plan ->
                (plan.width.toLong() * plan.height <= 702_000 || maxOf(plan.width, plan.height) <= 1111) shouldBe true
                val spans = plan.places.map { if (layout == JoinLayout.STACKED) it.top to it.bottom else it.left to it.right }
                    .sortedBy { it.first }
                spans.first().first shouldBe 0
                spans.last().second shouldBe if (layout == JoinLayout.STACKED) plan.height else plan.width
                spans.zipWithNext().forEach { (a, b) -> a.second shouldBe b.first }
            }
        }
    }

    private fun group(pages: String, vararg joins: PageJoin) =
        groupJoined(pages.map { it.toString() }, joins.toList()) { it }.map { it.pages.joinToString("") }

    private fun join(names: String) = PageJoin(names.map { it.toString() }, JoinLayout.STACKED)

    @Test
    fun `joined pages show where the first one was`() {
        group("abcde") shouldBe listOf("a", "b", "c", "d", "e")
        group("abcde", join("bc")) shouldBe listOf("a", "bc", "d", "e")
        group("abcde", join("db"), join("ae")) shouldBe listOf("ae", "db", "c")
    }

    @Test
    fun `pages that are gone or taken are left out`() {
        group("abd", join("bcd")) shouldBe listOf("a", "bd")
        group("abd", join("bc")) shouldBe listOf("a", "b", "d")
        group("abcd", join("ab"), join("bcd")) shouldBe listOf("ab", "cd")
    }

    private fun page(index: Int, name: String) = ReaderPage(index).apply {
        fileName = name
        fileSize = 10
        canDelete = true
        status = Page.State.Ready
    }

    @Test
    fun `a joined page can't be deleted and those after it move up`() {
        val pages = joinPages(listOf(page(0, "1.png"), page(1, "2.png"), page(2, "3.png")), listOf(PageJoin(listOf("1.png", "2.png"), JoinLayout.STACKED)))
        pages.map { it.index } shouldBe listOf(0, 1)
        pages.map { it.fileNames } shouldBe listOf(listOf("1.png", "2.png"), listOf("3.png"))
        pages.map { it.canDelete } shouldBe listOf(false, true)
        pages.map { it.canJoin } shouldBe listOf(true, true)
        pages.map { it.fileSize } shouldBe listOf(20, 10)
        pages.all { it.status == Page.State.Ready } shouldBe true
    }

    @Test
    fun `videos and moving images are never joined`() {
        val video = page(1, "2.mp4").apply { video = PageVideo { mockk() } }
        val pages = listOf(page(0, "1.png"), video, page(2, "3.GIF"))
        val joined = joinPages(pages, listOf(PageJoin(listOf("1.png", "2.mp4", "3.GIF"), JoinLayout.STACKED)))
        joined shouldBe pages
        joined.map { it.canJoin } shouldBe listOf(true, false, false)
    }

    private fun pair(pages: String, singles: String = "") =
        PagePairs.group(pages.toList()) { it in singles }.map { it.joinToString("") }

    @Test
    fun `pages go two by two around single ones`() {
        pair("abcdef") shouldBe listOf("ab", "cd", "ef")
        pair("abcde") shouldBe listOf("ab", "cd", "e")
        pair("abcdef", singles = "a") shouldBe listOf("a", "bc", "de", "f")
        pair("abcdef", singles = "d") shouldBe listOf("ab", "c", "d", "ef")
        pair("a") shouldBe listOf("a")
        pair("") shouldBe emptyList()
    }

    @Test
    fun `shifting starts after the last wide page`() {
        val pages = "abcdef".toList()
        PagePairs.findStart(pages, 4) { false } shouldBe 0
        PagePairs.findStart(pages, 4) { it == 'b' } shouldBe 2
        PagePairs.findStart(pages, 1) { it == 'b' } shouldBe 2
        PagePairs.findStart(pages, 5) { it == 'f' } shouldBe 5
    }

    private fun orders() = PageOrders(mockk<Context> { every { filesDir } returns folder })

    @Test
    fun `joins and orders are kept apart and move along`() {
        // As 0.5.0 wrote it
        File(folder, "page-orders.json").writeText("""{"M/1":["b","a"]}""")
        orders().apply {
            get("M/1") shouldBe listOf("b", "a")
            join("M/1", listOf("a", "b"), JoinLayout.STACKED)
            join("M/1", listOf("c", "d"), JoinLayout.LEFT_FIRST)
            join("M/1", listOf("b", "c"), JoinLayout.RIGHT_FIRST)
            move("M/1", "M/2")
        }
        orders().apply {
            getJoins("M/1") shouldBe emptyList()
            getJoins("M/2") shouldBe listOf(PageJoin(listOf("b", "c"), JoinLayout.RIGHT_FIRST))
            separate("M/2", listOf("c"))
            getJoins("M/2") shouldBe emptyList()
            get("M/2") shouldBe listOf("b", "a")
            remove("M/2")
        }
        orders().get("M/2").shouldBeNull()
    }
}
