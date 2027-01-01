package runiyomi.desk

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import org.junit.jupiter.api.Test
import java.time.LocalDate

/** The sums behind the reports for admins. The website does the same ones, see site/test/report.test.js. */
class ReportTest {

    private val today = LocalDate.of(2027, 1, 10)
    private fun day(text: String) = LocalDate.parse(text)
    private fun row(day: String, version: String, n: Int) = Downloads(version = version, day = day, n = n)
    private val rows = listOf(row("2026-12-31", "0.9.0", 2), row("2027-01-02", "0.10.0", 3), row("2027-01-02", "0.9.0", 1))

    @Test
    fun `A table keeps commas, quotes and line breaks in their cell`() {
        csv(listOf(listOf("Name", "Count"), listOf("A \"b\", c\nd", 3))) shouldBe "\ufeff\"Name\",\"Count\"\r\n\"A \"\"b\"\", c\nd\",3\r\n"
    }

    @Test
    fun `What someone wrote is never run as a formula`() {
        for (start in listOf("=", "+", "-", "@", "\t", "\r")) csv(listOf(listOf("${start}HYPERLINK(\"x\")"))) shouldStartWith "\ufeff\"'$start"
        csv(listOf(listOf(-3, null))) shouldBe "\ufeff-3,\"\"\r\n"
    }

    @Test
    fun `The last days count today, and there are as many before them`() {
        span(Period.WEEK, today) shouldBe Span(day("2027-01-04"), today, Days(day("2026-12-28"), day("2027-01-03")), byMonth = false)
    }

    @Test
    fun `A year goes by month, and so does a long time`() {
        val year = span(Period.YEAR, today)
        year.byMonth shouldBe true
        year.from shouldBe day("2026-02-01")
        year.before shouldBe Days(day("2025-02-01"), day("2026-01-31"))
        span(Period.ALL, today, day("2026-12-30")) shouldBe Span(day("2026-12-30"), today, null, byMonth = false)
        span(Period.ALL, today, day("2026-01-30")).byMonth shouldBe true
    }

    @Test
    fun `Empty days and months are steps too`() {
        steps(rows, Span(day("2026-12-31"), day("2027-01-02"), null, byMonth = false)) shouldBe listOf("2026-12-31" to 2, "2027-01-01" to 0, "2027-01-02" to 4)
        steps(rows, Span(day("2026-11-15"), day("2027-01-02"), null, byMonth = true)) shouldBe listOf("2026-11" to 0, "2026-12" to 2, "2027-01" to 4)
    }

    @Test
    fun `The largest part comes first, and the unknown one last`() {
        parts(rows) { it.version } shouldBe listOf("0.10.0" to 3, "0.9.0" to 3)
        val places = listOf(Downloads(country = null, n = 9), Downloads(country = "NG", n = 1), Downloads(country = "DE", n = 2))
        parts(places) { it.country } shouldBe listOf("DE" to 2, "NG" to 1, null to 9)
    }

    @Test
    fun `It says in words how it compares`() {
        val week = span(Period.WEEK, today)
        compare(5, 3, week) shouldBe "2 more than the 7 days before"
        compare(1, 3, week) shouldBe "2 fewer than the 7 days before"
        compare(3, 3, week) shouldBe "Same as the 7 days before"
        compare(3, 0, span(Period.ALL, today)) shouldBe "Since the start"
        compare(3, 0, span(Period.YEAR, today)) shouldBe "3 more than the 12 months before"
    }

    @Test
    fun `A scale ends on a number that is easy to halve`() {
        listOf(0, 3, 7, 11, 21, 90, 250).map(::top) shouldBe listOf(2, 4, 8, 20, 30, 100, 300)
    }
}
