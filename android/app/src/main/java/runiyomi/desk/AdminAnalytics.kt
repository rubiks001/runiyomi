package runiyomi.desk

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import eu.kanade.presentation.util.Screen
import java.time.LocalDate

/** Every number there is, for a period, and as a report to keep. */
class AdminAnalyticsScreen : Screen() {

    @Composable
    override fun Content() = AdminPage("Analytics", AdminWebsite::analytics) { seen, _, _ ->
        val context = LocalContext.current
        val save = rememberTableSaver()
        var period by rememberSaveable { mutableStateOf(Period.MONTH) }
        var version by rememberSaveable { mutableStateOf("") }
        val versions = remember(seen) { seen.downloads.map { it.version }.distinct().sortedWith(byVersion.reversed()) }
        var view by rememberSaveable { mutableStateOf(View.DOWNLOADS) }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            View.entries.forEachIndexed { i, one ->
                SegmentedButton(one == view, { view = one }, SegmentedButtonDefaults.itemShape(i, View.entries.size), icon = {}) { Text(one.title, maxLines = 1, style = MaterialTheme.typography.labelMedium) }
            }
        }
        Choice("Period", Period.entries.map { it.name to it.title }, period.name, Modifier.fillMaxWidth()) { period = Period.valueOf(it) }
        if (view == View.DOWNLOADS) Choice("Downloads of", listOf("" to "Every version") + versions.map { it to it }, version, Modifier.fillMaxWidth()) { version = it }

        val numbers = remember(seen, period, version) { Numbers(seen, period, version) }
        if (view == View.DOWNLOADS) Tiles(numbers.tiles.take(2)) else if (view == View.PEOPLE) Tiles(numbers.tiles.drop(2))
        numbers.report.filter { viewOf(it.title) == view }.forEach { part ->
            if (part.chart.isNotEmpty()) Columns(part.title, part.chart, part.title.lowercase()) else Bars(part.title, part.rows, part.note)
        }
        if (view == View.DOWNLOADS) Hint("Counted once for each device, version and file. “Direct link” is one without a mark, like a copied link.")
        Exports(
            "Save these numbers",
            onPdf = { print(context, numbers.file, reportHtml("Analytics", numbers.about, numbers.report)) },
            tables = listOf(
                "Everything as table (CSV)" to { save(numbers.file, csv(numbers.everything)) },
                "Downloads as table (CSV)" to { save(numbers.downloadsFile, csv(numbers.everyDownload)) },
            ),
        )
    }
}

private val NAMES = mapOf(
    "arm64" to "64-bit (newer phones)", "arm32" to "32-bit (older phones)", "phone" to "Phone", "tablet" to "Tablet", "computer" to "Computer",
    "website" to "Website", "app" to "Update in the app", "link" to "Direct link",
)
private val STATES = listOf("new" to "Signed in, not asked yet", "asked" to "Waiting for you", "more" to "Waiting for an answer", "yes" to "Accepted", "no" to "Declined", "out" to "Shut out")

private fun named(one: String?) = NAMES[one] ?: one ?: "Not known"

private fun size(bytes: Long) = if (bytes < 1_000_000) "${number(bytes / 1000)} KB" else "${number(bytes / 100_000 / 10.0)} MB"

/** One thing at a time on the screen. A report has all of them. */
internal enum class View(val title: String) { DOWNLOADS("Downloads"), PEOPLE("People"), LAYOUTS("Layouts"), SPACE("Space") }

/** Where a part of the report belongs on the screen. */
internal fun viewOf(title: String) = when (title) {
    "New accounts", "Accounts now", "Authors now", "Languages of authors" -> View.PEOPLE
    RATINGS -> View.LAYOUTS
    FULLNESS -> View.SPACE
    else -> View.DOWNLOADS
}

private const val RATINGS = "Layout ratings, last 12 months"
private const val FULLNESS = "How full it is"

/** What the analytics say for a [period], in the order it's shown, for the screen and for the reports. */
internal class Numbers(private val seen: Analytics, private val period: Period, private val version: String) {

    private val downloads = seen.downloads.filter { version.isEmpty() || it.version == version }
    private val joined = seen.accounts.days
    private val today = LocalDate.parse(seen.today)
    private val span = span(period, today, (downloads + joined).minOfOrNull { it.day }?.let(LocalDate::parse) ?: today)
    private val now = downloads.inside(span.days)
    private val before = { rows: List<Counted> -> span.before?.let { total(rows.inside(it)) } ?: 0 }
    private val range = "${date(span.from.toString())} to ${date(span.to.toString())}"

    val file = "runiyomi-analytics-${span.from}-to-${span.to}"
    val downloadsFile = "runiyomi-downloads-${span.from}-to-${span.to}"
    val about = "${period.title}, $range${if (version.isEmpty()) "" else " · downloads of $version"}"

    private val updates = now.filter { it.via == "app" }
    private val newAccounts = total(joined.inside(span.days))

    /** Two for [View.DOWNLOADS], then two for [View.PEOPLE]. */
    val tiles = listOf(
        TileText(number(total(now)), "Downloads", compare(total(now), before(downloads), span)),
        TileText(number(total(updates)), "Updates in the app", "Counted in the downloads"),
        TileText(number(newAccounts), "New accounts", compare(newAccounts, before(joined), span)),
        TileText(number(seen.accounts.active), "Active accounts", "In the last 30 days, of ${number(seen.accounts.all)}"),
    )

    private val split: List<Pair<String, List<Pair<String, Int>>>> = listOf<Triple<String, (Downloads) -> String?, (String?) -> String>>(
        Triple("App version", { it.version }, ::named),
        Triple("Country", { it.country }, ::countryName),
        Triple("Device", { it.device }, ::named),
        Triple("Downloaded from", { it.via }, ::named),
        Triple("File", { it.file }, ::named),
    ).map { (title, key, say) -> title to parts(now, key).map { (one, n) -> say(one) to n } }

    private val states = STATES.map { (id, title) -> title to (seen.authors.states[id] ?: 0) }.filter { it.second > 0 }
    private val languages = seen.authors.languages.map { languageName(it.lang) to it.n }
    private val accounts = with(seen.accounts) { listOf("All" to all, "With a saved library" to syncing, "Phones signed in" to phones) }
    private val rated = seen.ratings.filter { it.n > 0 }

    private val verdict: String
        get() {
            val leader = seen.ratings.find { it.layout == seen.best }
            val ahead = rated.firstOrNull()
            return when {
                leader != null -> "${leader.name} is clearly ahead: a good time to make it the one new users start with."
                ahead == null -> "No ratings yet."
                ahead.n < seen.enough -> "Not enough to decide yet: ${ahead.name} is first, and needs ${number(seen.enough - ahead.n)} more. A layout with only a few ratings comes later in the list."
                else -> "Too close to decide."
            }
        }

    private class Fullness(val title: String, val used: Long, val most: Long, val say: (Long) -> String)

    private val fullness = with(seen.use) {
        listOf(
            Fullness("Room for libraries", bytes, room, ::size),
            Fullness("Written today", writesToday, writesADay, ::number),
            Fullness("Emails today", emailsToday, emailsADay, ::number),
            Fullness("Emails this month", emailsThisMonth, emailsAMonth, ::number),
        )
    }

    val report: List<ReportPart> = buildList {
        fun add(title: String, rows: List<Pair<String, Int>>) = add(ReportPart(title, counts(rows), note = "Nothing yet.".takeIf { rows.isEmpty() }))
        add(ReportPart("Downloads", chart = steps(downloads, span)))
        add(ReportPart("New accounts", chart = steps(joined, span)))
        split.forEach { (title, rows) -> add(title, rows) }
        add("Accounts now", accounts)
        add("Authors now", states)
        if (languages.isNotEmpty()) add("Languages of authors", languages)
        add(ReportPart(RATINGS, rated.map { Bar(it.name, (it.average ?: 0.0) / 5, "${"%.1f".format(ADMIN_LOCALE, it.average ?: 0.0)} of 5 (${number(it.n)})") }, note = verdict))
        add(
            ReportPart(
                FULLNESS,
                fullness.map {
                    val share = it.used.toDouble() / it.most
                    Bar(it.title, share, "${it.say(it.used)} of ${it.say(it.most)}${if (share > 0.8) ", nearly full" else ""}", isFull = share > 0.8)
                },
                note = "Everything stops by itself before it costs money.",
            ),
        )
    }

    private val by = if (span.byMonth) "month" else "day"

    val everything: List<List<Any?>> = buildList {
        add(listOf("Report", "What", "Number"))
        add(listOf("Period", range, ""))
        add(listOf("Downloads of", version.ifEmpty { "Every version" }, ""))
        add(listOf("Downloads", "Total", total(now)))
        add(listOf("Downloads", "Updates in the app", total(updates)))
        split.forEach { (title, rows) -> rows.forEach { (name, n) -> add(listOf("Downloads: $title", name, n)) } }
        steps(downloads, span).forEach { (at, n) -> add(listOf("Downloads: $by", at, n)) }
        accounts.forEach { (name, n) -> add(listOf("Accounts", name, n)) }
        add(listOf("Accounts", "Active in the last 30 days", seen.accounts.active))
        add(listOf("Accounts", "New in this period", newAccounts))
        steps(joined, span).forEach { (at, n) -> add(listOf("New accounts: $by", at, n)) }
        states.forEach { (name, n) -> add(listOf("Authors", name, n)) }
        languages.forEach { (name, n) -> add(listOf("Authors: language", name, n)) }
        rated.forEach {
            add(listOf("Layout ratings: average", it.name, Math.round((it.average ?: 0.0) * 100) / 100.0))
            add(listOf("Layout ratings: how many", it.name, it.n))
        }
        fullness.forEach {
            add(listOf("${it.title}: used", "", it.used))
            add(listOf("${it.title}: most", "", it.most))
        }
    }

    val everyDownload: List<List<Any?>> = listOf(listOf("Day", "Version", "File", "Device", "From", "Country", "Downloads")) +
        now.sortedBy { it.day }.map { listOf(it.day, it.version, it.file, it.device, it.via, countryName(it.country), it.n) }
}
