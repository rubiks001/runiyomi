package runiyomi.desk

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.util.system.copyToClipboard
import java.io.IOException
import kotlinx.serialization.SerializationException

private val TABS = listOf(ProblemDesk.OPEN to "Open", ProblemDesk.FIXED to "Fixed")

/** Where the app crashed or froze, to tick off. */
class AdminCrashesScreen : Screen() {

    @Composable
    override fun Content() = AdminPage("Crashes", AdminWebsite::crashes) { desk, work, website ->
        var tab by rememberSaveable { mutableStateOf(ProblemDesk.OPEN) }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            TABS.forEachIndexed { at, (id, name) ->
                val n = desk.of(id).size
                SegmentedButton(selected = tab == id, onClick = { tab = id }, shape = SegmentedButtonDefaults.itemShape(at, TABS.size)) { Text(if (n == 0) name else "$name $n", maxLines = 1) }
            }
        }
        val here = desk.of(tab)
        if (here.isEmpty()) {
            Hint(if (tab == ProblemDesk.OPEN) "No crashes, as far as anyone sent one." else "What you tick off as fixed comes here. It opens again by itself when a newer version crashes the same way.")
        }
        here.forEach { Crash(it, work, website) }
        Hint("The app asks before it sends one. Reports are removed after half a year.")
    }
}

@Composable
private fun Crash(crash: CrashDesk.One, work: PageWork<CrashDesk>, website: AdminWebsite) {
    var isOpen by rememberSaveable(crash.id) { mutableStateOf(false) }
    var isRemoving by remember { mutableStateOf(false) }
    Panel {
        Text(
            listOf(crashKind(crash.what), counted(crash.n, "time", "times"), counted(crash.phones, "phone", "phones"), time(crash.since)).joinToString(" · "),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        SelectionContainer { Text(crash.title, style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr)) }
        Hint("${if (crash.versions.size > 1) "Versions" else "Version"} ${crash.versions.joinToString().ifEmpty { "unknown" }}")
        if (crash.came) Hint("You ticked it off, but a newer version crashed the same way.")
        crash.texts.take(3).forEach { Text("“$it”", style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content), modifier = Modifier.fillMaxWidth()) }
        if (!isOpen && crash.note.isNotEmpty()) Hint("Your note: ${crash.note}")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (crash.state == ProblemDesk.OPEN) {
                Button(onClick = { work.run("Ticked off.") { website.changeCrash(crash.id, state = ProblemDesk.FIXED) } }, enabled = !work.isBusy) { Text("Fixed") }
            } else {
                OutlinedButton(onClick = { work.run("It’s open again.") { website.changeCrash(crash.id, state = ProblemDesk.OPEN) } }, enabled = !work.isBusy) { Text("Open again") }
            }
            TextButton(onClick = { isOpen = !isOpen }) { Text(if (isOpen) "Less" else "Reports and logs") }
        }
        if (isOpen) {
            var note by rememberSaveable(crash.note) { mutableStateOf(crash.note) }
            OutlinedTextField(
                note,
                { note = it.take(1000) },
                label = { Text("Your own note") },
                supportingText = { Text("Users never see it.") },
                textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Content),
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { work.run("The note is saved.") { website.changeCrash(crash.id, note = note) } }, enabled = !work.isBusy && note != crash.note) { Text("Save note") }
                TextButton(onClick = { isRemoving = true }, enabled = !work.isBusy) { Text("Remove") }
            }
            Reports(crash, website)
        }
    }
    if (isRemoving) {
        Sure("Remove this crash?", "All its reports go too. If it happens again, it comes back as a new one.", "Remove", onClose = { isRemoving = false }) { work.run("Removed.") { website.removeCrash(crash.id) } }
    }
}

/** The logs are long, so they come when someone wants them. */
@Composable
private fun Reports(crash: CrashDesk.One, website: AdminWebsite) {
    val context = LocalContext.current
    var reports by remember(crash.id, crash.n) { mutableStateOf<List<CrashReport>?>(null) }
    var hasFailed by remember { mutableStateOf(false) }
    LaunchedEffect(crash.id, crash.n, hasFailed) {
        if (hasFailed || reports != null) return@LaunchedEffect
        try {
            reports = website.crashReports(crash.id)
        } catch (_: IOException) {
            hasFailed = true
        } catch (_: SerializationException) {
            hasFailed = true
        }
    }
    val all = reports
    if (hasFailed) {
        OutlinedButton(onClick = { hasFailed = false }) { Text("The reports didn’t load. Try again") }
    } else if (all == null) {
        Hint("One moment…")
    } else {
        all.forEach { report ->
            HorizontalDivider()
            Text(time(report.made), style = MaterialTheme.typography.labelLarge)
            if (report.text.isNotEmpty()) Text("“${report.text}”", style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content), modifier = Modifier.fillMaxWidth())
            SelectionContainer { Hint(report.facts()) }
            SelectionContainer {
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    Text(
                        listOf(report.log, if (report.steps.isEmpty()) "" else "Before that:\n${report.steps}").filter { it.isNotEmpty() }.joinToString("\n\n"),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
                        softWrap = false,
                    )
                }
            }
            OutlinedButton(onClick = { context.copyToClipboard("Runiyomi", report.whole(crash)) }) { Text("Copy everything") }
        }
    }
}
