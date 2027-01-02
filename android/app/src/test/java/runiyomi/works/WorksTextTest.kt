package runiyomi.works

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.i18n.MR

class WorksTextTest {

    @Test
    fun `The number of a chapter can be typed in the digits of any language`() {
        numberOf("12") shouldBe 12.0
        numberOf(" 1,5 ") shouldBe 1.5
        numberOf("\u0661\u0662") shouldBe 12.0
        listOf("", "-1", "1.234", "100000", "a", "1.").map(::numberOf).any { it != null } shouldBe false
    }

    @Test
    fun `The next chapter follows the last one`() {
        val manga = Work(1, "A")
        manga.next shouldBe 1
        manga.copy(chapters = listOf(WorkChapter(1, 2.5, state = "open"), WorkChapter(2, 1.0, state = "no"))).next shouldBe 3
        // One that was cut off is sent again
        manga.copy(chapters = listOf(WorkChapter(1, 3.0, state = "up"), WorkChapter(2, 2.0, state = "open"))).next shouldBe 3
    }

    @Test
    fun `An author with nothing but deleted manga still finds them`() {
        Works().isEmpty shouldBe true
        Works(gone = listOf(Deleted("series", 1, "A"))).isEmpty shouldBe false
        Works(open = true).isEmpty shouldBe false
    }

    @Test
    fun `A problem names the file, and unknown ones are still said`() {
        WorkProblem("picture", "3.png").said() shouldBe Said(MR.strings.works_e_picture, listOf("3.png"))
        WorkProblem("something new").said() shouldBe Said(MR.strings.account_problem_broken)
    }
}
