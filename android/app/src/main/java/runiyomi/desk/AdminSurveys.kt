package runiyomi.desk

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Questions that the app asks once, and what people answered. */
class AdminSurveysScreen : Screen() {

    @Composable
    override fun Content() = AdminPage("Surveys", AdminWebsite::surveys) { (today, all), work, website ->
        val context = LocalContext.current
        val navigator = LocalNavigator.currentOrThrow
        val save = rememberTableSaver()
        val name = "runiyomi-surveys-$today"
        var ending by remember { mutableStateOf<Survey?>(null) }
        var removing by remember { mutableStateOf<Survey?>(null) }

        Hint("The app asks each question once. Nobody can see who answered.")
        Button(onClick = { navigator.push(AdminSurveyScreen(null)) }, modifier = Modifier.fillMaxWidth()) { Text("New survey") }
        if (all.isEmpty()) {
            Hint("There are no surveys yet. Start with a ready-made question, they are in all 11 languages.")
            return@AdminPage
        }
        all.forEach { one ->
            SurveyCard(one, today) {
                if (one.stopped == null && one.ends >= today) OutlinedButton(onClick = { navigator.push(AdminSurveyScreen(one.id)) }, enabled = !work.isBusy) { Text("Change") }
                if (one.open) {
                    OutlinedButton(onClick = { ending = one }, enabled = !work.isBusy) { Text("End now") }
                } else {
                    OutlinedButton(onClick = { removing = one }, enabled = !work.isBusy) { Text("Remove") }
                }
            }
        }
        Exports(
            "Save the answers",
            onPdf = { print(context, name, reportHtml("Surveys", counted(all.size, "survey", "surveys"), all.map { ReportPart(it.question, answers(it), note = about(it, today)) })) },
            tables = listOf(
                "Everything as table (CSV)" to {
                    val rows = all.flatMap { one -> one.counts.map { (answer, n) -> listOf(one.question, one.starts, one.ends, one.state(today), answer, n) } }
                    save(name, csv(listOf(listOf("Question", "First day", "Last day", "State", "Answer", "Number")) + rows))
                },
            ),
        )
        ending?.let { one ->
            Sure("End this survey now?", "The app stops asking it. Its answers stay here.", "End it", onClose = { ending = null }) {
                work.run("The survey has ended. Its answers stay here.") { website.endSurvey(one.id) }
            }
        }
        removing?.let { one ->
            val n = one.results.n
            Sure("Remove this survey?", if (n > 0) "${counted(n, "answer goes", "answers go")} with it. This can’t be undone." else "This can’t be undone.", "Remove", onClose = { removing = null }) {
                work.run("The survey is removed.") { website.removeSurvey(one.id) }
            }
        }
    }
}

private fun about(one: Survey, today: String) =
    "${one.state(today)} · ${date(one.starts)} to ${date(one.ends)} · in ${one.words.size} of ${SURVEY_LANGUAGES.size + 1} languages · by ${one.by}"

private fun answers(one: Survey): List<Bar> {
    val n = one.results.n
    return one.counts.map { (answer, part) -> Bar(answer, if (n == 0) 0.0 else part.toDouble() / n, if (n == 0) "0" else "${number(part)} (${Math.round(100.0 * part / n)}%)") }
}

@Composable
private fun SurveyCard(one: Survey, today: String, buttons: @Composable () -> Unit) {
    var isMore by rememberSaveable { mutableStateOf(false) }
    val n = one.results.n
    // What is over is one line, until someone wants to look at it again
    var isOpen by rememberSaveable { mutableStateOf(one.open || one.starts > today) }
    if (!isOpen) return Folded(one.question) { isOpen = true }
    Panel {
        Text(one.question, style = MaterialTheme.typography.titleMedium)
        Hint(about(one, today))
        if (one.starts <= today) {
            Text(counted(n, "answer", "answers") + one.results.average?.let { ", ${"%.1f".format(ADMIN_LOCALE, it)} of 5 on average" }.orEmpty(), style = MaterialTheme.typography.titleSmall)
            answers(one).forEach { BarRow(it) }
        }
        if (n > 0) TextButton(onClick = { isMore = !isMore }) { Text(if (isMore) "Less" else "More about the answers") }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { buttons() }
    }
    if (isMore) {
        val last = minOf(one.stopped?.let { Instant.ofEpochMilli(it).toString().take(10) } ?: one.ends, today)
        val (first, end) = LocalDate.parse(one.starts) to LocalDate.parse(last)
        Columns("Answers over time", steps(one.results.days, Span(first, end, null, byMonth = ChronoUnit.DAYS.between(first, end) > 92)), "answers")
        Bars("Language of the app", counts(one.results.languages.map { languageName(it.lang) to it.n }))
    }
}

private val json = Json
private val wordsSaver = Saver<Map<String, Words>, String>(save = { json.encodeToString(it) }, restore = { json.decodeFromString(it) })

private fun ready(context: Context): List<ReadySurvey> = context.assets.open("desk/surveys.json").bufferedReader().use { json.decodeFromString(it.readText()) }

/**
 * Writing a survey, or changing one. Once it has started, only its last day can change, as the answers wouldn't fit the question any more.
 *
 * @param id which one, or null for a new one.
 */
class AdminSurveyScreen(private val id: Int?) : Screen() {

    @Composable
    override fun Content() = AdminPage(if (id == null) "New survey" else "Change the survey", AdminWebsite::surveys) { (today, all), work, website ->
        val context = LocalContext.current
        val navigator = LocalNavigator.currentOrThrow
        val old = all.find { it.id == id }
        if (id != null && old == null) {
            LaunchedEffect(Unit) { navigator.pop() }
            return@AdminPage
        }
        val isLocked = old != null && old.starts <= today
        val templates = remember { ready(context) }
        var template by rememberSaveable { mutableStateOf("") }
        var kind by rememberSaveable { mutableStateOf(old?.kind ?: Survey.CHOICE) }
        var words by rememberSaveable(stateSaver = wordsSaver) { mutableStateOf(old?.words.orEmpty()) }
        var starts by rememberSaveable { mutableStateOf(old?.starts ?: today) }
        var ends by rememberSaveable { mutableStateOf(old?.ends ?: LocalDate.parse(today).plusDays(14).toString()) }
        var isOpen by rememberSaveable { mutableStateOf(false) }

        if (old == null) {
            Choice("Start from", listOf("" to "My own question") + templates.mapIndexed { i, one -> "$i" to one.name }, template, Modifier.fillMaxWidth()) {
                template = it
                val one = it.toIntOrNull()?.let(templates::get)
                kind = one?.kind ?: Survey.CHOICE
                words = one?.words.orEmpty()
            }
        }
        if (isLocked) Hint("This survey has started, so only its last day can change. Otherwise the answers wouldn’t fit the question any more.")
        Choice("Kind", listOf(Survey.CHOICE to "One of several answers", Survey.CUBES to "1 to 5 cubes"), kind, Modifier.fillMaxWidth(), enabled = !isLocked) { kind = it }
        Wording("en", kind, words["en"] ?: Words(), isLocked) { words = words + ("en" to it) }
        DayField("First day", starts, Modifier.fillMaxWidth(), first = today, enabled = !isLocked) { starts = it }
        DayField("Last day", ends, Modifier.fillMaxWidth(), first = maxOf(today, starts)) { ends = it }

        val filled = SURVEY_LANGUAGES.count { words[it]?.question.orEmpty().isNotBlank() }
        TextButton(onClick = { isOpen = !isOpen }) { Text("${if (isOpen) "Hide" else "Show"} the other languages ($filled of ${SURVEY_LANGUAGES.size} filled in)") }
        if (isOpen) {
            Hint("People see English where a language is empty.")
            SURVEY_LANGUAGES.forEach { lang ->
                Title(languageName(lang))
                Wording(lang, kind, words[lang] ?: Words(), isLocked) { words = words + (lang to it) }
            }
        }
        Button(
            onClick = {
                val sent = surveyWords(kind, words)
                when (val wrong = surveyProblem(kind, sent)) {
                    null -> work.runSaying({ _: Unit ->
                        val said = if (old != null) "The change is saved." else if (starts <= today) "The survey is open. The app asks it from now on." else "The survey starts on ${date(starts)}."
                        // The page with all of them comes back, so this one can't say it
                        context.toast(said)
                        navigator.pop()
                        null
                    }) { website.saveSurvey(id, kind, sent, starts, ends) }
                    "en" -> work.tell(adminError("survey"))
                    else -> {
                        isOpen = true
                        work.tell("${languageName(wrong)} needs a question and as many answers as the English one. Or leave it empty.")
                    }
                }
            },
            enabled = !work.isBusy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (old == null) "Save the survey" else "Save the change") }
    }
}

/** One language: the question, and the answers below each other. */
@Composable
private fun Wording(lang: String, kind: String, words: Words, isLocked: Boolean, onChange: (Words) -> Unit) {
    val style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
    OutlinedTextField(
        value = words.question,
        onValueChange = { onChange(words.copy(question = it.take(200))) },
        label = { Text(if (lang == "en") "Question in English" else "Question") },
        enabled = !isLocked,
        textStyle = style,
        modifier = Modifier.fillMaxWidth(),
    )
    if (kind == Survey.CUBES) return
    OutlinedTextField(
        value = words.answers.joinToString("\n"),
        onValueChange = { onChange(words.copy(answers = if (it.isEmpty()) emptyList() else it.split("\n"))) },
        label = { Text("Answers") },
        supportingText = { Text("One on each line, 2 to 6 of them") },
        enabled = !isLocked,
        minLines = 3,
        textStyle = style,
        modifier = Modifier.fillMaxWidth(),
    )
}
