package runiyomi.reading

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter

class WhereStoppedTest {

    /** Chapters 1 to [count] in the order they are read, with [read] finished. */
    private fun chapters(count: Int, vararg read: Int) = (1..count).map { Chapter.create().copy(id = it.toLong(), read = it in read) }

    @Test
    fun `it goes on with the chapter that was opened last, whatever was skipped before it`() {
        chapters(20).whereStopped(15)?.id shouldBe 15L
        chapters(20, 1, 2).whereStopped(15)?.id shouldBe 15L
        // Going back to an earlier one counts too
        chapters(20, 1, 2, 3, 15).whereStopped(4)?.id shouldBe 4L
    }

    @Test
    fun `after a finished chapter comes the next one that wasn't read`() {
        chapters(20, 15).whereStopped(15)?.id shouldBe 16L
        chapters(20, 15, 16, 17).whereStopped(15)?.id shouldBe 18L
    }

    @Test
    fun `with nothing after it, it stays where it is and doesn't go back to what was skipped`() {
        chapters(20, 20).whereStopped(20)?.id shouldBe 20L
        chapters(3, 1, 2, 3).whereStopped(3)?.id shouldBe 3L
    }

    @Test
    fun `without anything opened it begins with the first that wasn't read`() {
        chapters(3, 1).whereStopped(null)?.id shouldBe 2L
        // The source took the chapter away
        chapters(3).whereStopped(99)?.id shouldBe 1L
        chapters(2, 1, 2).whereStopped(null) shouldBe null
        emptyList<Chapter>().whereStopped(1) shouldBe null
    }
}
