package runiyomi.desk

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.util.system.openInBrowser
import java.time.Instant

/** Authors who asked to publish, and what an admin decides about them. */
class AdminAuthorsScreen : Screen() {

    @Composable
    override fun Content() = AdminPage("Authors", AdminWebsite::authors) { (all, isSuper), work, website ->
        var sought by rememberSaveable { mutableStateOf("") }
        var shown by rememberSaveable { mutableStateOf("") }
        if (all.isEmpty()) {
            Hint("Nobody has asked to publish yet. You get an email when someone does.")
            return@AdminPage
        }
        OutlinedTextField(sought, { sought = it }, label = { Text("Search") }, placeholder = { Text("Name, address or link") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        val groups = AUTHOR_GROUPS.map { (state, title) -> state to "$title (${all.count { it.state == state }})" }
        Choice("Show", listOf("" to "Everyone (${all.size})") + groups, shown) { shown = it }

        val words = sought.trim()
        val fitting = all.filter { one -> listOf(one.pen, one.email, one.link, one.about).any { it.orEmpty().contains(words, ignoreCase = true) } && (shown.isEmpty() || one.state == shown) }
        if (fitting.isEmpty()) Hint(if (words.isEmpty()) "There is nobody here." else "No author fits what you typed.")
        AUTHOR_GROUPS.forEach { (state, title) ->
            val here = fitting.filter { it.state == state }
            if (here.isEmpty()) return@forEach
            Title("$title (${here.size})")
            here.forEach { one ->
                key(one.id, one.state) {
                    val onDestroy = { work.run("It’s gone for good.") { website.destroyAuthor(one.id) } }.takeIf { isSuper }
                    RequestCard(one, isBusy = work.isBusy, onEmpty = { work.tell(adminError("wrong")) }, onDestroy) { next, note ->
                        work.run("Done. ${one.pen} gets an email.") { website.decide(one.id, next, note) }
                    }
                }
            }
        }
    }
}

/** What an author reads when it isn't a yes. */
private val REASONS = mapOf(
    "more" to "What do you want to ask?",
    "no" to "Why not? The author gets this by email.",
    "out" to "Why? The author gets this by email.",
)

@Composable
private fun RequestCard(author: Request, isBusy: Boolean, onEmpty: () -> Unit, onDestroy: (() -> Unit)?, onDecide: (state: String, note: String) -> Unit) {
    val context = LocalContext.current
    var note by rememberSaveable { mutableStateOf("") }
    var asking by rememberSaveable { mutableStateOf(false) }
    var next by rememberSaveable { mutableStateOf("") }
    var isOpen by rememberSaveable { mutableStateOf(author.state == "asked") }
    if (!isOpen) return Folded(author.pen.orEmpty()) { isOpen = true }
    val link = author.link.orEmpty()
    Panel {
        Text(author.pen.orEmpty(), style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content))
        author.leaving?.let { Text("This account was deleted. It comes back if they sign in before ${time(it)}. Until then readers don’t see their manga.", color = MaterialTheme.colorScheme.error) }
        if (author.leaving != null && onDestroy != null) DestroyButton("the account of ${author.pen.orEmpty()} and all their manga", isBusy, onDestroy)
        Text(author.about.orEmpty(), style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
        // Only what the website let through opens
        if (link.startsWith("https://")) TextButton(onClick = { context.openInBrowser(link) }) { Text(link) }
        val decided = author.decided?.takeIf { author.state != "asked" }?.let { " · decided ${time(it)}${author.by?.let { by -> " by $by" }.orEmpty()}" }.orEmpty()
        Hint("${author.email.orEmpty()} · ${languageName(author.lang)} · asked ${time(author.asked ?: 0)}$decided")
        if (!author.note.isNullOrEmpty()) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("Last message to the author", style = MaterialTheme.typography.labelLarge)
                    Text(author.note, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        val why = REASONS[next]
        if (why == null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DECISIONS[author.state].orEmpty().forEach { (to, title) ->
                    if (to == "yes") Button({ onDecide(to, "") }, enabled = !isBusy) { Text(title) } else OutlinedButton({ next = to }, enabled = !isBusy) { Text(title) }
                }
            }
        } else {
            // Only a yes needs no words, so the field for them comes when it's something else
            OutlinedTextField(value = note, onValueChange = { note = it.take(1000) }, label = { Text(why) }, minLines = 3, modifier = Modifier.fillMaxWidth())
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { if (note.isBlank()) onEmpty() else if (next == "out") asking = true else onDecide(next, note) },
                    enabled = !isBusy,
                ) { Text(if (next == "more") "Send" else DECISIONS[author.state].orEmpty().firstOrNull { it.first == next }?.second ?: "Send") }
                TextButton({ next = "" }) { Text("Cancel") }
            }
        }
    }
    if (asking) Sure("Shut out ${author.pen}?", "They can’t publish any more. You can let them back in later.", "Shut out", onClose = { asking = false }) { onDecide("out", note) }
}

/** Who is an admin, and what each of them may do. Only super admins get here. */
class AdminTeamScreen(private val me: String) : Screen() {

    @Composable
    override fun Content() = AdminPage("Admins", AdminWebsite::team) { (supers, admins), work, website ->
        var email by rememberSaveable { mutableStateOf("") }
        var removing by remember { mutableStateOf<Team.Member?>(null) }
        Hint("A new admin can only decide about authors, until you tick more.")
        OutlinedTextField(
            value = email,
            onValueChange = { email = it.trim() },
            label = { Text("Add an admin") },
            placeholder = { Text("name@example.com") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = {
                val to = email
                work.runSaying({ isMailed: Boolean ->
                    email = ""
                    if (isMailed) "$to is an admin now, and gets an email about it." else "$to is an admin now, but the email couldn’t be sent. Please tell them yourself."
                }) { website.add(to) }
            },
            enabled = email.contains('@') && !work.isBusy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Add and send an email") }

        admins.forEach { one ->
            Panel {
                Text(one.email, style = MaterialTheme.typography.titleSmall)
                Hint("Admin · added ${time(one.added)} by ${one.by}")
                Right.entries.forEach { right ->
                    Tick(right.title, right.id in one.rights, enabled = !work.isBusy) { isOn ->
                        work.run("${one.email} can ${if (isOn) "now" else "no longer"} use ${right.title}.") {
                            website.setRights(one.id, if (isOn) one.rights + right.id else one.rights - right.id)
                        }
                    }
                }
                TextButton(onClick = { removing = one }, enabled = !work.isBusy) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            }
        }
        supers.forEach {
            Panel {
                Text(it, style = MaterialTheme.typography.titleSmall)
                Hint(if (it == me) "Super admin · you" else "Super admin")
            }
        }
        removing?.let { one ->
            Sure("Remove ${one.email}?", "They lose access at once.", "Remove", onClose = { removing = null }) {
                work.run("${one.email} isn’t an admin any more.") { website.remove(one.id) }
            }
        }
    }
}

/** What every admin did in the last year. */
class AdminActivityScreen : Screen() {

    @Composable
    override fun Content() = AdminPage("Activity", { log() }) { start, work, website ->
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val save = rememberTableSaver()
        var who by rememberSaveable { mutableStateOf("") }
        var what by rememberSaveable { mutableStateOf("") }
        var from by rememberSaveable { mutableStateOf("") }
        var to by rememberSaveable { mutableStateOf("") }
        val wanted = Wanted(who, what, from, to)
        val list = remember { Entries(scope, website, work::tell) }
        LaunchedEffect(wanted) { list.show(wanted) }

        Hint("What every admin did in the last year.")
        Choice("Who", listOf("" to "Everyone") + start.people.map { it to it }, who, Modifier.fillMaxWidth()) { who = it }
        Choice("What", ACTIONS, what, Modifier.fillMaxWidth()) { what = it }
        DayField("From", from, Modifier.fillMaxWidth(), canClear = true) { from = it }
        DayField("To", to, Modifier.fillMaxWidth(), canClear = true) { to = it }

        val name = "runiyomi-activity-${Instant.now().toString().take(10)}"
        val about = listOfNotNull(who.ifEmpty { "Everyone" }, ACTIONS.find { it.first == what }?.second, from.ifEmpty { null }?.let { "from ${date(it)}" }, to.ifEmpty { null }?.let { "to ${date(it)}" })
        if (list.entries.isEmpty() && !list.isBusy) Hint("Nothing here fits.")
        list.entries.forEach { EntryRow(it) }
        if (list.hasMore) OutlinedButton(onClick = list::more, enabled = !list.isBusy, modifier = Modifier.fillMaxWidth()) { Text("Show older") }
        Exports(
            "Save this list",
            onPdf = {
                list.all { all ->
                    val rows = all.map { Bar("${time(it.at)}  ${it.who} ${it.did} ${it.about.orEmpty()} ${it.said.orEmpty()}", 0.0, "") }
                    print(context, name, reportHtml("Activity", about.joinToString(" · "), listOf(ReportPart(counted(all.size, "entry", "entries"), rows, hasBars = false))))
                }
            },
            tables = listOf(
                "Everything as table (CSV)" to {
                    list.all { all ->
                        val head = listOf(listOf("When", "Who", "What", "About", "Note"))
                        save(name, csv(head + all.map { listOf(Instant.ofEpochMilli(it.at), it.who, it.did, it.about, it.said) }))
                    }
                },
            ),
        )
    }
}
