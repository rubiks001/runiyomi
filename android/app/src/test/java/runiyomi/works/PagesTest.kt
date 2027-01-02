package runiyomi.works

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

/** What pages are made of a chapter, in the same way as on the website. */
class PagesTest {

    @TempDir
    lateinit var folder: File

    private val limits = Works.Limits(page = 100, pages = 4, chapter = 250)
    private var made = 0

    private fun source(name: String) = PageSource(name) { ByteArrayInputStream(ByteArray(0)) }
    private fun file(size: Int) = File(folder, "${made++}").apply { writeBytes(ByteArray(size)) }

    @Test
    fun `A page is made as wide as a phone needs, and never larger`() {
        pieces(2880, 4000, PageSize(1440, 85)) shouldContainExactly listOf(Piece(0, 4000, 1440, 2000))
        pieces(800, 1200, PageSize(1440, 85)) shouldContainExactly listOf(Piece(0, 1200, 800, 1200))
    }

    @Test
    fun `A long strip becomes several pages without a gap`() {
        val all = pieces(1000, 9001, PageSize(1440, 85))
        all.size shouldBe 3
        all.zipWithNext { a, b -> b.from shouldBe a.from + a.take }
        all.sumOf { it.take } shouldBe 9001
        all.all { it.height <= 4000 } shouldBe true
        pieces(1000, 9001, PageSize(800, 85, whole = true)) shouldContainExactly listOf(Piece(0, 9001, 800, 7201))
    }

    @Test
    fun `Only pictures are pages`() {
        listOf("a/01.JPG", "2.webp", "x.cbz/3.png").all(::isPage) shouldBe true
        listOf("a/info.xml", "a/.01.jpg", "__MACOSX/a/01.jpg", "jpg").any(::isPage) shouldBe false
    }

    @Test
    fun `What is too large is made once more, and smaller`() = runTest {
        val seen = mutableListOf<Int>()
        val pages = makePages(listOf(source("1"), source("2"), source("3")), limits, { _, size -> seen += size.widest; listOf(file(if (size.widest == 1440) 90 else 80)) }) { _, _ -> }
        seen shouldContainExactly listOf(1440, 1440, 1440, 1080, 1080, 1080)
        pages.map { it.length() } shouldContainExactly listOf(80L, 80L, 80L)
        folder.listFiles()!!.size shouldBe 3
    }

    @Test
    fun `A single page can be too large too`() = runTest {
        shouldThrow<WorkProblem> { makePages(listOf(source("1")), limits, { _, _ -> listOf(file(101)) }) { _, _ -> } }.reason shouldBe "large"
    }

    @Test
    fun `There can't be too many pages, also when strips were cut`() = runTest {
        shouldThrow<WorkProblem> { makePages(List(5) { source("$it") }, limits, { _, _ -> listOf(file(1)) }) { _, _ -> } }.reason shouldBe "pages"
        shouldThrow<WorkProblem> { makePages(List(2) { source("$it") }, limits, { _, _ -> List(3) { file(1) } }) { _, _ -> } }.reason shouldBe "pages"
    }

    @Test
    fun `The file that can't be opened is named`() = runTest {
        val problem = shouldThrow<WorkProblem> { makePages(listOf(source("1.png"), source("bad.png")), limits, { one, _ -> if (one.name == "bad.png") throw IOException() else listOf(file(1)) }) { _, _ -> } }
        problem.reason shouldBe "picture"
        problem.of shouldBe "bad.png"
    }

    @Test
    fun `Unpacking stops at what was agreed`() {
        val out = ByteArrayOutputStream()
        ByteArrayInputStream(ByteArray(10)).copyAtMost(out, 10) shouldBe 10
        shouldThrow<IOException> { ByteArrayInputStream(ByteArray(11)).copyAtMost(out, 10) }
    }
}
