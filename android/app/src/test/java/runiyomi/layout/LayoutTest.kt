package runiyomi.layout

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Test

class LayoutTest {

    private data class New(val manga: Long, val chapter: Long, val date: LocalDate)

    private val today = LocalDate(2026, 12, 31)
    private val yesterday = LocalDate(2026, 12, 30)
    private val items = listOf(
        New(1, 10, today),
        New(2, 20, today),
        New(1, 11, today),
        New(1, 12, yesterday),
    )

    private fun fold(fold: Boolean, open: List<String> = emptyList()) =
        foldUpdates(items, fold, open, New::date, New::manga, New::chapter)

    @Test
    fun `chapters of a manga on one day become one entry`() {
        fold(true) shouldBe listOf(
            UpdateEntry.Day(today),
            UpdateEntry.Group("group-2026-12-31-1", listOf(items[0], items[2]), isOpen = false),
            UpdateEntry.Chapter("chapter-2-20", items[1], isInGroup = false),
            UpdateEntry.Day(yesterday),
            UpdateEntry.Chapter("chapter-1-12", items[3], isInGroup = false),
        )
    }

    @Test
    fun `an open entry has its chapters below it`() {
        fold(true, listOf("group-2026-12-31-1")).subList(1, 4) shouldBe listOf(
            UpdateEntry.Group("group-2026-12-31-1", listOf(items[0], items[2]), isOpen = true),
            UpdateEntry.Chapter("chapter-1-10", items[0], isInGroup = true),
            UpdateEntry.Chapter("chapter-1-11", items[2], isInGroup = true),
        )
    }

    @Test
    fun `without folding every chapter stays where it is`() {
        fold(false).filterIsInstance<UpdateEntry.Chapter<New>>().map { it.item } shouldBe items
        fold(false).map { it.key }.toSet().size shouldBe 6
    }

    @Test
    fun `the number is left out of a name that has more to say`() {
        withoutNumber("Ep.03 The Price of Being 75", 3.0) shouldBe "The Price of Being 75"
        withoutNumber("Chapter 12.5: Extra", 12.5) shouldBe "Extra"
        withoutNumber("007 - The End", 7.0) shouldBe "The End"
        withoutNumber("Episode 3, The secret ingredients", 3.0) shouldBe "The secret ingredients"
    }

    @Test
    fun `a name stays as it is when the number isn't at the front or nothing is left`() {
        withoutNumber("Chapter 12", 12.0) shouldBe "Chapter 12"
        withoutNumber("Vol.1 Ch.4 Night", 4.0) shouldBe "Vol.1 Ch.4 Night"
        withoutNumber("100 days left", 5.0) shouldBe "100 days left"
        withoutNumber("2nd visit", 2.0) shouldBe "2nd visit"
        withoutNumber("Prologue", 0.0) shouldBe "Prologue"
    }

    @Test
    fun `the tone of a cover is the one most of its colour has`() {
        val blue = 0xFF2040C0.toInt()
        val red = 0xFFC02020.toInt()
        val white = 0xFFFFFFFF.toInt()
        val tone = findTone(IntArray(100) { if (it < 40) blue else if (it < 50) red else white }).shouldNotBeNull()
        (tone.hue in 220f..240f) shouldBe true
    }

    @Test
    fun `black and white covers have no tone`() {
        findTone(IntArray(100) { if (it % 2 == 0) 0xFF111111.toInt() else 0xFFF4F4F4.toInt() }).shouldBeNull()
        findTone(IntArray(0)).shouldBeNull()
        // A coloured corner doesn't count
        findTone(IntArray(100) { if (it < 3) 0xFFFF0000.toInt() else 0xFFFFFFFF.toInt() }).shouldBeNull()
    }

    @Test
    fun `things a layout has can be forced or left out`() {
        ByLayout.AS_LAYOUT.resolve(true) shouldBe true
        ByLayout.AS_LAYOUT.resolve(false) shouldBe false
        ByLayout.ALWAYS.resolve(false) shouldBe true
        ByLayout.NEVER.resolve(true) shouldBe false
    }

    private val titles = listOf(
        "20th Century", "Akira", "Astro", "Élan", "Echo", "Emma", "Hokusai", "Monster", "“Mushi”", "Nana", "Otoyo",
    )

    @Test
    fun `every letter points to its first title`() {
        findLetters(titles) shouldBe listOf(
            LetterMark("#", 0),
            LetterMark("A", 1),
            LetterMark("E", 3),
            LetterMark("H", 6),
            LetterMark("M", 7),
            LetterMark("N", 9),
            LetterMark("O", 10),
        )
        findLetters(titles.reversed()).map { it.letter } shouldBe listOf("O", "N", "M", "H", "E", "A", "#")
    }

    @Test
    fun `there are no letters for titles in another order or only a few`() {
        findLetters(titles.drop(1) + titles[1]) shouldBe emptyList()
        findLetters(titles.take(5)) shouldBe emptyList()
        findLetters(List(20) { "Akira $it" }) shouldBe emptyList()
    }

    @Test
    fun `there are no letters for titles sorted by size`() {
        // No letter comes twice, but they aren't in the order of the alphabet either
        val bySize = listOf("Cat", "Caminandes", "Give", "Pepper", "Little", "Hokusai", "Tagosaku", "Amber", "Amber 2", "Black")
        findLetters(bySize) shouldBe emptyList()
        findLetters(bySize.reversed()) shouldBe emptyList()
    }

    @Test
    fun `titles in other scripts have letters as well`() {
        val titles = listOf("Akira", "Berserk", "Claymore", "Ёлка", "Жук", "Зима", "أمل", "بحر", "あさ", "かぜ", "さくら")
        findLetters(titles).size shouldBe 11
    }

    @Test
    fun `letters are spread evenly when there is no room for all`() {
        val marks = List(26) { LetterMark(('A' + it).toString(), it) }
        marks.thinOut(30) shouldBe marks
        marks.thinOut(6).map { it.letter } shouldBe listOf("A", "F", "K", "P", "U", "Z")
        marks.thinOut(0) shouldBe emptyList()
    }
}
