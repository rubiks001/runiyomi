package runiyomi.desk

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.util.system.toast
import java.time.LocalDate
import kotlinx.serialization.json.Json
import mihon.app.di.appGraph
import runiyomi.brand.RuniyomiCube
import runiyomi.today.LookPicture
import runiyomi.today.Message
import runiyomi.today.MessageDialog
import runiyomi.today.MessageLook

/** Messages to everyone who uses the app. */
class AdminMessagesScreen : Screen() {

    @Composable
    override fun Content() = AdminPage("Messages", AdminWebsite::messages) { (today, all), work, website ->
        val context = LocalContext.current
        val navigator = LocalNavigator.currentOrThrow
        var stopping by remember { mutableStateOf<Messages.Sent?>(null) }
        var removing by remember { mutableStateOf<Messages.Sent?>(null) }
        val looks = remember { ready(context).looks }
        Hint("Everyone sees a message once. Each phone looks for new ones every 15 minutes while the app is open.")
        Button(onClick = { navigator.push(AdminMessageScreen()) }, modifier = Modifier.fillMaxWidth()) { Text("New message") }
        if (all.isEmpty()) Hint("There are no messages yet.")
        all.forEach { one ->
            val words = one.words["en"] ?: MessageWords()
            Panel {
                Text(words.title, style = MaterialTheme.typography.titleMedium)
                Text(words.text, style = MaterialTheme.typography.bodyMedium)
                one.link?.let { Hint(it) }
                Hint("${one.state(today)} · ${looks.find { it.id == one.look }?.name ?: "Plain"} · ${date(one.starts)} to ${date(one.ends)} · in ${one.words.size} of ${SURVEY_LANGUAGES.size + 1} languages · by ${one.by}")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (one.stopped == null && one.ends >= today) OutlinedButton(onClick = { stopping = one }, enabled = !work.isBusy) { Text("Stop") }
                    if (!one.open) OutlinedButton(onClick = { removing = one }, enabled = !work.isBusy) { Text("Remove") }
                }
            }
        }
        stopping?.let { one ->
            Sure("Stop this message?", "Whoever hasn’t seen it yet won’t see it any more. It can’t be started again.", "Stop it", onClose = { stopping = null }) {
                work.run("The message is stopped.") {
                    website.endMessage(one.id)
                    context.askAgain()
                }
            }
        }
        removing?.let { one ->
            Sure("Remove this message?", "This can’t be undone.", "Remove", onClose = { removing = null }) {
                work.run("The message is removed.") { website.removeMessage(one.id) }
            }
        }
    }
}

/** So that whoever sends or stops a message sees on their own phone that it worked. */
private fun Context.askAgain() = appGraph.today.run {
    forget()
    opened()
}

private val json = Json

private fun ready(context: Context): ReadyMessages = context.assets.open("desk/messages.json").bufferedReader().use { json.decodeFromString(it.readText()) }
private val wordsSaver = Saver<Map<String, MessageWords>, String>(save = { json.encodeToString(it) }, restore = { json.decodeFromString(it) })

/** Writing a message. Once it's sent, it can only be stopped, as some people have read it by then. */
class AdminMessageScreen : Screen() {

    @Composable
    override fun Content() = AdminPage("New message", AdminWebsite::messages) { (today), work, website ->
        val context = LocalContext.current
        val navigator = LocalNavigator.currentOrThrow
        var words by rememberSaveable(stateSaver = wordsSaver) { mutableStateOf(emptyMap<String, MessageWords>()) }
        val (looks, templates) = remember { ready(context) }
        var template by rememberSaveable { mutableStateOf("") }
        var look by rememberSaveable { mutableStateOf(Messages.PLAIN) }
        var link by rememberSaveable { mutableStateOf("") }
        var starts by rememberSaveable { mutableStateOf(today) }
        var ends by rememberSaveable { mutableStateOf(LocalDate.parse(today).plusDays(14).toString()) }
        var isOpen by rememberSaveable { mutableStateOf(false) }
        var shown by remember { mutableStateOf<Message?>(null) }
        var isSending by remember { mutableStateOf(false) }

        /** Does [then] with what was typed, if it's all there. */
        fun check(then: (Map<String, MessageWords>) -> Unit) {
            val typed = messageWords(words)
            when (val wrong = messageProblem(typed)) {
                null -> then(typed)
                "en" -> work.tell(adminError("message"))
                else -> {
                    isOpen = true
                    work.tell("${languageName(wrong)} needs a title and a text. Or leave both empty.")
                }
            }
        }

        Choice("Start with", listOf("" to "An empty message") + templates.mapIndexed { i, one -> "$i" to one.name }, template, Modifier.fillMaxWidth()) {
            template = it
            val one = it.toIntOrNull()?.let(templates::get)
            look = one?.look ?: Messages.PLAIN
            words = one?.words.orEmpty()
        }
        Title("Design")
        Looks(looks, look) { look = it }
        Wording("en", words["en"] ?: MessageWords()) { words = words + ("en" to it) }
        OutlinedTextField(
            value = link,
            onValueChange = { link = it.trim() },
            label = { Text("Link") },
            supportingText = { Text("Only if the message needs a button that opens a page, starting with https://") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
        DayField("First day", starts, Modifier.fillMaxWidth(), first = today) { starts = it }
        DayField("Last day", ends, Modifier.fillMaxWidth(), first = starts) { ends = it }
        Hint("Versions older than 1.0.0 show the same words without the design.")

        val filled = SURVEY_LANGUAGES.count { words[it]?.title.orEmpty().isNotBlank() }
        TextButton(onClick = { isOpen = !isOpen }) { Text("${if (isOpen) "Hide" else "Show"} the other languages ($filled of ${SURVEY_LANGUAGES.size} filled in)") }
        if (isOpen) {
            Hint("People see English where a language is empty.")
            SURVEY_LANGUAGES.forEach { lang ->
                Title(languageName(lang))
                Wording(lang, words[lang] ?: MessageWords()) { words = words + (lang to it) }
            }
        }
        OutlinedButton(
            onClick = { check { typed -> shown = typed.getValue("en").let { Message(0, it.title, it.text, link.ifEmpty { null }, look) } } },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("See how it looks") }
        Button(onClick = { check { isSending = true } }, enabled = !work.isBusy, modifier = Modifier.fillMaxWidth()) { Text("Send to everyone") }

        shown?.let { MessageDialog(it, onClose = { shown = null }) }
        if (isSending) {
            val from = if (starts <= today) "From now on" else "From ${date(starts)}"
            Sure("Send this to everyone?", "$from it pops up for everyone who uses the app, until ${date(ends)}. It can’t be changed after that, only stopped.", "Send", onClose = { isSending = false }) {
                work.runSaying({ _: Unit ->
                    context.toast(if (starts <= today) "The message is sent." else "The message starts on ${date(starts)}.")
                    navigator.pop()
                    null
                }) {
                    website.sendMessage(messageWords(words), look, link, starts, ends)
                    context.askAgain()
                }
            }
        }
    }
}

/** Every look as a small moving picture. */
@Composable
private fun Looks(looks: List<ReadyMessages.Look>, value: String, onChange: (String) -> Unit) {
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        looks.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { one ->
                    val isChosen = one.id == value
                    val colors = MaterialTheme.colorScheme
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(MaterialTheme.shapes.medium)
                            .border(if (isChosen) 3.dp else 1.dp, if (isChosen) colors.primary else colors.outlineVariant, MaterialTheme.shapes.medium)
                            .selectable(isChosen, role = Role.RadioButton) { onChange(one.id) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val look = MessageLook.of(one.id)
                        if (look == null) {
                            Box(Modifier.fillMaxWidth().height(64.dp).background(colors.surfaceContainerHigh), contentAlignment = Alignment.Center) { RuniyomiCube(Modifier.height(36.dp)) }
                        } else {
                            LookPicture(look, height = 64.dp, cube = 0.dp)
                        }
                        Text(one.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, modifier = Modifier.padding(6.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun Wording(lang: String, words: MessageWords, onChange: (MessageWords) -> Unit) {
    val style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
    OutlinedTextField(
        value = words.title,
        onValueChange = { onChange(words.copy(title = it.replace('\n', ' ').take(80))) },
        label = { Text(if (lang == "en") "Title in English" else "Title") },
        textStyle = style,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = words.text,
        onValueChange = { onChange(words.copy(text = it.take(1000))) },
        label = { Text(if (lang == "en") "Message in English" else "Message") },
        minLines = 4,
        textStyle = style,
        modifier = Modifier.fillMaxWidth(),
    )
}
