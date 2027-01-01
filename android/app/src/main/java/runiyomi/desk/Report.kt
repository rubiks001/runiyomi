package runiyomi.desk

import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

// The sums behind the reports for admins. Nothing here touches the screen. The website does the same ones in report.js.

enum class Period(val title: String, val days: Long) {
    WEEK("Last 7 days", 7),
    MONTH("Last 30 days", 30),
    QUARTER("Last 90 days", 90),
    YEAR("Last 12 months", 365),
    ALL("All time", 0),
}

/** Both ends count. */
data class Days(val from: LocalDate, val to: LocalDate)

/** @param before the same time before it, to compare with. */
data class Span(val from: LocalDate, val to: LocalDate, val before: Days?, val byMonth: Boolean) {
    val days get() = Days(from, to)
}

private const val MANY_DAYS = 92

/** @param first the first day that there is anything about. */
fun span(period: Period, today: LocalDate, first: LocalDate = today): Span = when (period) {
    Period.ALL -> Span(first, today, null, byMonth = ChronoUnit.DAYS.between(first, today) > MANY_DAYS)
    Period.YEAR -> {
        val start = today.withDayOfMonth(1).minusMonths(11)
        Span(start, today, Days(start.minusMonths(12), start.minusDays(1)), byMonth = true)
    }
    else -> {
        val from = today.minusDays(period.days - 1)
        Span(from, today, Days(from.minusDays(period.days), from.minusDays(1)), byMonth = false)
    }
}

fun total(rows: List<Counted>) = rows.sumOf { it.n }

fun <T : Counted> List<T>.inside(days: Days): List<T> = filter { it.day >= days.from.toString() && it.day <= days.to.toString() }

/** How many there were on each day or in each month, also when there were none. */
fun steps(rows: List<Counted>, span: Span): List<Pair<String, Int>> {
    val name = { day: String -> if (span.byMonth) day.take(7) else day }
    val sums = rows.inside(span.days).groupingBy { name(it.day) }.fold(0) { sum, row -> sum + row.n }
    return generateSequence(span.from) { it.plusDays(1) }.takeWhile { it <= span.to }.map { name(it.toString()) }.distinct().map { it to (sums[it] ?: 0) }.toList()
}

/** What the rows are made of, the largest first. What isn't known comes last. */
fun <T : Counted> parts(rows: List<T>, key: (T) -> String?): List<Pair<String?, Int>> =
    rows.groupingBy(key).fold(0) { sum, row -> sum + row.n }.toList()
        .sortedWith(compareBy<Pair<String?, Int>> { it.first == null }.thenByDescending { it.second }.thenByDescending(byVersion) { it.first.orEmpty() })

/** 0.10.0 is newer than 0.9.0. */
val byVersion = Comparator<String> { a, b ->
    val (left, right) = listOf(a, b).map { text -> text.split('.').map { it.toIntOrNull() } }
    if (null in left || null in right) return@Comparator a.compareTo(b)
    (0..<maxOf(left.size, right.size)).map { (left.getOrNull(it) ?: 0).compareTo(right.getOrNull(it) ?: 0) }.firstOrNull { it != 0 } ?: 0
}

fun compare(now: Int, before: Int, span: Span): String {
    val days = span.before ?: return "Since the start"
    val long = if (span.byMonth) "12 months" else "${ChronoUnit.DAYS.between(days.from, days.to) + 1} days"
    val more = now - before
    return if (more == 0) "Same as the $long before" else "${number(abs(more))} ${if (more > 0) "more" else "fewer"} than the $long before"
}

/** The most a scale has to show, rounded up to a number that is easy to halve. */
fun top(most: Int): Int {
    val step = 10.0.pow(floor(log10(maxOf(most, 1).toDouble()))).roundToInt()
    return maxOf(2, listOf(1, 2, 3, 4, 6, 8, 10).map { it * step }.first { it >= most && it % 2 == 0 })
}

/** A table for a spreadsheet. Cells that start like a formula get an apostrophe, as authors write some of them. */
fun csv(rows: List<List<Any?>>): String = rows.joinToString("", prefix = "\ufeff") { row ->
    row.joinToString(",", postfix = "\r\n") { value ->
        if (value is Number) return@joinToString value.toString()
        val text = value?.toString().orEmpty()
        val safe = if (text.firstOrNull() in setOf('=', '+', '-', '@', '\t', '\r')) "'$text" else text
        "\"${safe.replace("\"", "\"\"")}\""
    }
}

/** The pages for admins are in English, like the ones on the website. */
internal val ADMIN_LOCALE: Locale = Locale.UK

fun number(value: Number): String = NumberFormat.getInstance(ADMIN_LOCALE).format(value)

/** @param at a day, or a month as 2027-01. */
fun stepName(at: String, isShort: Boolean = false): String =
    if (at.length == 7) {
        YearMonth.parse(at).atDay(1).said("MMM yyyy")
    } else {
        LocalDate.parse(at).said(if (isShort) "d MMM" else "d MMM yyyy")
    }
