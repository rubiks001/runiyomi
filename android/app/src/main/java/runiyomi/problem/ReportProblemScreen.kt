package runiyomi.problem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.util.Screen
import eu.kanade.presentation.util.relativeTimeSpanString
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.util.system.openInBrowser
import eu.kanade.tachiyomi.util.system.toast
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.launch
import mihon.app.di.appGraph
import runiyomi.account.AccountRefusal
import runiyomi.account.ErrorText
import runiyomi.today.Message
import runiyomi.today.MessageDialog
import tachiyomi.core.common.Constants
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

/** Why a report didn't arrive. */
internal fun problemError(reason: String): StringResource = when (reason) {
    "phone", "place", "everyone" -> MR.strings.problem_limit
    "quick" -> MR.strings.account_error_quick
    "email" -> MR.strings.account_error_email
    "offline" -> MR.strings.account_problem_offline_now
    else -> MR.strings.problem_failed
}

/** Says what doesn't work, right from the app, and shows how the earlier reports are going. */
class ReportProblemScreen : Screen() {

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val navigator = LocalNavigator.currentOrThrow
        val scope = rememberCoroutineScope()
        val problems = remember { context.appGraph.problems }
        val sent by problems.sent.collectAsState()
        var mark by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
        var kind by rememberSaveable { mutableStateOf<ProblemKind?>(null) }
        var text by rememberSaveable { mutableStateOf("") }
        var mail by rememberSaveable { mutableStateOf("") }
        var hasLog by rememberSaveable { mutableStateOf(false) }
        var isBusy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<StringResource?>(null) }

        LaunchedEffect(Unit) { problems.refresh(isAsked = true) }
        // They are all on this page
        DisposableEffect(Unit) { onDispose { problems.heard() } }

        fun send() {
            val about = kind
            if (about == null || text.trim().length < Problems.SHORTEST) {
                error = if (about == null) MR.strings.problem_choose else MR.strings.problem_short
                return
            }
            isBusy = true
            error = null
            scope.launch {
                try {
                    problems.tell(mark, about, text, mail, if (hasLog && about != ProblemKind.IDEA) problems.errorLog() else "")
                    context.toast(MR.strings.problem_sent)
                    mark = UUID.randomUUID().toString()
                    kind = null
                    text = ""
                    hasLog = false
                } catch (e: AccountRefusal) {
                    error = problemError(e.reason)
                } catch (_: IOException) {
                    error = problemError("offline")
                } finally {
                    isBusy = false
                }
            }
        }

        Scaffold(topBar = { AppBar(title = stringResource(MR.strings.report_problem), navigateUp = navigator::pop, scrollBehavior = it) }) { contentPadding ->
            Column(
                modifier = Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(contentPadding),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(stringResource(MR.strings.problem_intro), style = MaterialTheme.typography.bodyLarge)
                    Head(MR.strings.problem_about)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProblemKind.entries.forEach { one ->
                            FilterChip(selected = kind == one, onClick = { kind = one }, label = { Text(stringResource(one.title)) })
                        }
                    }
                    val style = LocalTextStyle.current.copy(textDirection = TextDirection.Content)
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it.take(Problems.LONGEST) },
                        label = { Text(stringResource(if (kind == ProblemKind.IDEA) MR.strings.problem_idea_text else MR.strings.problem_text)) },
                        supportingText = { if (kind != ProblemKind.IDEA) Text(stringResource(MR.strings.problem_hint)) },
                        textStyle = style,
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = mail,
                        onValueChange = { mail = it.take(254) },
                        label = { Text(stringResource(MR.strings.problem_mail)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (kind != ProblemKind.IDEA) {
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(hasLog, role = Role.Checkbox) { hasLog = it },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Checkbox(checked = hasLog, onCheckedChange = null)
                            Text(stringResource(MR.strings.problem_log), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    val about = remember { problems.about() }
                    Text(
                        stringResource(MR.strings.problem_sends, listOfNotNull("Runiyomi ${about["version"]}", "Android ${about["android"]}", about["phone"]).joinToString(", ")),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ErrorText(error)
                    Button(onClick = ::send, enabled = !isBusy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(MR.strings.originals_send)) }
                    TextButton(
                        onClick = { context.openInBrowser("${Constants.URL_REPORT}&v=${BuildConfig.VERSION_NAME}") },
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) { Text(stringResource(MR.strings.problem_by_mail)) }

                    if (sent.isNotEmpty()) Head(MR.strings.problem_yours)
                    sent.forEach { Sent(it) }
                }
            }
        }
    }
}

/** Tells once that a reported problem is fixed, or what the answer is. */
@Composable
fun ProblemNewsDialog(problem: SentProblem, onClose: () -> Unit) {
    val lines = listOfNotNull(
        stringResource(if (problem.isIdea) MR.strings.problem_idea_done else MR.strings.problem_is_fixed).takeIf { problem.isFixed },
        problem.text.take(120).trim() + if (problem.text.length > 120) "…" else "",
        problem.answer.takeIf { it.isNotEmpty() }?.let { "Rubiks: $it" },
    )
    MessageDialog(Message(-1, stringResource(if (problem.isIdea) MR.strings.problem_idea else MR.strings.problem_news), lines.joinToString("\n\n")), onClose)
}

@Composable
private fun Head(text: StringResource) {
    Text(stringResource(text), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp).semantics { heading() })
}

@Composable
private fun Sent(problem: SentProblem) {
    val style = TextDirection.Content
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = if (problem.isFixed) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val kind = ProblemKind.entries.find { it.id == problem.kind } ?: ProblemKind.OTHER
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(problem.word), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Text("${stringResource(kind.title)} · ${relativeTimeSpanString(problem.at)}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f).align(Alignment.CenterVertically))
            }
            Text(problem.text, style = MaterialTheme.typography.bodyMedium.copy(textDirection = style), maxLines = 4, modifier = Modifier.fillMaxWidth())
            if (problem.answer.isNotEmpty()) {
                Text("Rubiks:", style = MaterialTheme.typography.labelLarge)
                Text(problem.answer, style = MaterialTheme.typography.bodyMedium.copy(textDirection = style), modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
