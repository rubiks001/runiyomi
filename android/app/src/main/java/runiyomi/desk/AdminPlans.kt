package runiyomi.desk

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.util.Screen
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit

/** When something happens in the app: the yearly event, and the surveys that are open or coming. */
class AdminScheduleScreen : Screen() {

    @Composable
    override fun Content() = AdminPage("Schedule", AdminWebsite::schedule) { plan, work, website ->
        val today = LocalDate.parse(plan.today)
        val event = plan.event
        var isOn by rememberSaveable { mutableStateOf(event.on) }
        var name by rememberSaveable { mutableStateOf(event.name) }
        var from by rememberSaveable { mutableStateOf(event.from) }
        var to by rememberSaveable { mutableStateOf(event.to) }

        Title("Yearly event")
        Panel { Text(event.says(today)) }
        Tick("Show it in the app every year", isOn) { isOn = it }
        YearlyDay("First", from) { from = it }
        YearlyDay("Last", to) { to = it }
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(40) },
            label = { Text("Name") },
            supportingText = { Text("Shown as you type it, in every language. Leave it empty for the name that the app has in each language.") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Hint("The app shows it from its first day to its last day. Days change at midnight UTC. This works from a version of the app that has the event.")
        Button(onClick = { work.run("The yearly event is saved.") { website.saveEvent(isOn, name, from, to) } }, enabled = !work.isBusy, modifier = Modifier.fillMaxWidth()) { Text("Save") }

        Title("Surveys that are open or coming")
        if (plan.surveys.isEmpty()) Hint("None.")
        plan.surveys.forEach {
            val away = ChronoUnit.DAYS.between(today, LocalDate.parse(it.starts)).toInt()
            Panel {
                Text(it.question, style = MaterialTheme.typography.titleSmall)
                Hint("${if (away <= 0) "Open now" else "Starts in ${counted(away, "day", "days")}"} · ${date(it.starts)} to ${date(it.ends)}")
            }
        }
    }
}

/** A day of any year, as 12-31. */
@Composable
private fun YearlyDay(label: String, value: String, onChange: (String) -> Unit) {
    val (month, day) = value.split("-").map(String::toInt)
    // In a year without a 29 February, so that it's there every year
    val most = { of: Int -> YearMonth.of(2027, of).lengthOfMonth() }
    val save = { newMonth: Int, newDay: Int -> onChange("%02d-%02d".format(ADMIN_LOCALE, newMonth, minOf(newDay, most(newMonth)))) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Choice("$label day", (1..most(month)).map { "$it" to "$it" }, "$day", Modifier.weight(2f)) { save(month, it.toInt()) }
        Choice("Month", Month.entries.map { "${it.value}" to it.getDisplayName(TextStyle.FULL, ADMIN_LOCALE) }, "$month", Modifier.weight(3f)) { save(it.toInt(), day) }
    }
}

/** What is the same for everyone. A change is saved at once. */
class AdminSettingsScreen : Screen() {

    @Composable
    override fun Content() = AdminPage("Settings", AdminWebsite::settings) { shared, work, website ->
        val best = shared.nameOf(shared.best)?.let { "now $it" } ?: "not clear yet, so what the app has"
        Title("Layout for new users")
        Choice(
            label = "New users start with",
            options = listOf("" to "What the app has by itself", SharedSettings.BEST to "The highest rated one ($best)") + shared.layouts.map { it.id to it.name },
            value = shared.layout,
            modifier = Modifier.fillMaxWidth(),
            enabled = !work.isBusy,
        ) { work.run("The layout for new users is saved.") { website.setLayout(it) } }
        Hint("Only for people who are new. Whoever uses the app already keeps their layout. This works from version 0.17.0 of the app.")

        Title("Requests of authors")
        Tick("Pause new requests", shared.paused, enabled = !work.isBusy) {
            work.run(if (it) "New authors can’t ask to publish for now." else "New authors can ask to publish again.") { website.setPaused(it) }
        }
        Hint("New authors then see that requests are paused. Authors you asked something can still answer, and everyone can still sign in.")

        Title("Manga of authors")
        Tick("Authors can upload", shared.uploads, enabled = !work.isBusy) {
            work.run(if (it) "Authors can upload now." else "Nobody can upload for now.") { website.setUploads(it) }
        }
        Hint("While this is off, nobody can send or change anything. Readers still see what is published.")
        Tick("18+ manga is allowed", shared.adult, enabled = !work.isBusy) {
            work.run(if (it) "18+ manga is allowed now." else "Readers see no 18+ manga any more.") { website.setAdult(it) }
        }
        Hint("Before you switch this on, check what Cloudflare and the payment provider allow. While it’s off, readers see no 18+ manga at all.")
    }
}
