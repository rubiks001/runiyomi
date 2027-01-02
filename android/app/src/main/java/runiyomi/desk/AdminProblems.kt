package runiyomi.desk

import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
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
import androidx.core.net.toUri
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.util.system.toast

private val TABS = listOf(ProblemDesk.OPEN to "Open", ProblemDesk.FIXED to "Fixed", ProblemDesk.SPAM to "Spam")

/** What users reported, to tick off. */
class AdminProblemsScreen : Screen() {

    @Composable
    override fun Content() = AdminPage("Problems", AdminWebsite::problems) { desk, work, website ->
        var tab by rememberSaveable { mutableStateOf(ProblemDesk.OPEN) }
        var kind by rememberSaveable { mutableStateOf("") }
        var sought by rememberSaveable { mutableStateOf("") }
        var isEmptying by remember { mutableStateOf(false) }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            TABS.forEachIndexed { at, (id, name) ->
                val n = desk.of(id).size
                SegmentedButton(selected = tab == id, onClick = { tab = id }, shape = SegmentedButtonDefaults.itemShape(at, TABS.size)) { Text(if (n == 0) name else "$name $n", maxLines = 1) }
            }
        }
        val here = desk.of(tab)
        // With a handful there is nothing to look for
        if (here.size > 5 || kind.isNotEmpty() || sought.isNotEmpty()) {
            OutlinedTextField(sought, { sought = it }, label = { Text("Search") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Choice("About", listOf("" to "Everything") + here.map { it.kind }.plus(kind).filter { it.isNotEmpty() }.distinct().map { it to problemKind(it) }, kind, Modifier.fillMaxWidth()) { kind = it }
        }
        val shown = here.sought(kind, sought)
        if (shown.isEmpty()) {
            Hint(
                when {
                    here.isNotEmpty() -> "Nothing fits."
                    tab == ProblemDesk.OPEN -> "Nothing is broken, as far as anyone told you."
                    tab == ProblemDesk.FIXED -> "What you tick off as fixed comes here, and is removed after half a year."
                    else -> "No spam. What looks like it comes here by itself, and is removed after 30 days."
                },
            )
        }
        shown.forEach { one -> Problem(one, work, website) }
        if (tab == ProblemDesk.SPAM && here.isNotEmpty()) OutlinedButton(onClick = { isEmptying = true }, enabled = !work.isBusy, modifier = Modifier.fillMaxWidth()) { Text("Delete all spam") }
        if (desk.choices.isNotEmpty()) {
            Choice("Reports from one phone", desk.choices.map { "$it" to if (it == 0) "None: reports are off" else "$it a day" }, "${desk.aDay}", Modifier.fillMaxWidth(), enabled = !work.isBusy) {
                work.run("Saved.") { website.limitProblems(it.toInt()) }
            }
            Hint("One home can send ten a day in all. When reports are off, people can still write you an email.")
        }
        if (isEmptying) {
            Sure("Delete all spam?", "It can’t be brought back. Blocked phones stay blocked.", "Delete", onClose = { isEmptying = false }) { work.run("The spam is gone.") { website.emptySpam() } }
        }
    }
}

@Composable
private fun Problem(one: ProblemDesk.Problem, work: PageWork<ProblemDesk>, website: AdminWebsite) {
    val context = LocalContext.current
    var isOpen by rememberSaveable(one.id) { mutableStateOf(false) }
    var hasLog by rememberSaveable(one.id) { mutableStateOf(false) }
    var isBlocking by remember { mutableStateOf(false) }
    val style = LocalTextStyle.current.copy(textDirection = TextDirection.Content)
    fun move(state: String, said: String) = work.run(said) { website.changeProblem(one.id, state = state) }
    Panel {
        Text(
            listOfNotNull(problemKind(one.kind), "${one.n} times".takeIf { one.n > 1 }, time(if (one.isFromWebsite) one.since else one.made)).joinToString(" · "),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        SelectionContainer { Text(one.text, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content), maxLines = if (isOpen) Int.MAX_VALUE else 6, modifier = Modifier.fillMaxWidth()) }
        if (one.from().isNotEmpty()) Hint(one.from())
        if (one.state == ProblemDesk.SPAM) Hint(whySpam(one.why))
        if (one.blocked) Hint("This phone is blocked.")
        if (one.before > 0) Hint(counted(one.before, "report came from this phone before.", "reports came from this phone before."))
        if (!isOpen && one.note.isNotEmpty()) Hint("Your note: ${one.note}")
        if (!isOpen && one.answer.isNotEmpty()) Hint("You answered: ${one.answer}")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (one.state) {
                ProblemDesk.OPEN -> Button(onClick = { move(ProblemDesk.FIXED, "Ticked off.") }, enabled = !work.isBusy) { Text(if (one.kind == "idea") "Done" else "Fixed") }
                else -> OutlinedButton(onClick = { move(ProblemDesk.OPEN, "It’s open again.") }, enabled = !work.isBusy) { Text("Open again") }
            }
            if (one.state == ProblemDesk.OPEN && !one.isFromWebsite) OutlinedButton(onClick = { move(ProblemDesk.SPAM, "Moved to the spam.") }, enabled = !work.isBusy) { Text("Spam") }
            TextButton(onClick = { isOpen = !isOpen }) { Text(if (isOpen) "Less" else "More") }
        }
        if (isOpen) {
            if (!one.isFromWebsite) {
                var answer by rememberSaveable(one.answer) { mutableStateOf(one.answer) }
                OutlinedTextField(
                    answer,
                    { answer = it.take(500) },
                    label = { Text("Answer") },
                    supportingText = { Text("The phone that sent it shows this, as you write it.") },
                    textStyle = style,
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { work.run("The answer is on its way.") { website.changeProblem(one.id, answer = answer) } }, enabled = !work.isBusy && answer != one.answer) { Text("Send answer") }
                    if (one.state == ProblemDesk.OPEN) {
                        OutlinedButton(onClick = { work.run("Ticked off, with your answer.") { website.changeProblem(one.id, state = ProblemDesk.FIXED, answer = answer) } }, enabled = !work.isBusy && answer.isNotBlank()) { Text(if (one.kind == "idea") "Answer and done" else "Answer and fixed") }
                    }
                }
            }
            var note by rememberSaveable(one.note) { mutableStateOf(one.note) }
            OutlinedTextField(note, { note = it.take(1000) }, label = { Text("Your own note") }, supportingText = { Text("Users never see it.") }, textStyle = style, modifier = Modifier.fillMaxWidth())
            OutlinedButton(onClick = { work.run("The note is saved.") { website.changeProblem(one.id, note = note) } }, enabled = !work.isBusy && note != one.note) { Text("Save note") }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (one.mail.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            val mail = Intent(Intent.ACTION_SENDTO, "mailto:${one.mail}".toUri()).putExtra(Intent.EXTRA_SUBJECT, if (one.kind == "idea") "Your idea about Runiyomi" else "Your report about Runiyomi")
                            runCatching { context.startActivity(mail) }.onFailure { context.toast(one.mail) }
                        },
                    ) { Text("Write to ${one.mail}") }
                }
                if (one.log.isNotEmpty()) TextButton(onClick = { hasLog = !hasLog }) { Text(if (hasLog) "Hide the error log" else "Error log") }
                if (!one.isFromWebsite) {
                    TextButton(onClick = { if (one.blocked) work.run("It can send reports again.") { website.blockProblems(one.id, false) } else isBlocking = true }, enabled = !work.isBusy) { Text(if (one.blocked) "Unblock this phone" else "Block this phone") }
                }
            }
            if (hasLog) {
                SelectionContainer {
                    Row(Modifier.horizontalScroll(rememberScrollState())) { Text(one.log, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr)) }
                }
            }
        }
    }
    if (isBlocking) {
        Sure("Block this phone?", "Nothing it sends reaches you any more, and it isn’t told so. What it sent and is still open goes to the spam.", "Block", onClose = { isBlocking = false }) {
            work.run("The phone is blocked.") { website.blockProblems(one.id, true) }
        }
    }
}
