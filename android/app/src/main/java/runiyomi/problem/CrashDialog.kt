package runiyomi.problem

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import dev.icerock.moko.resources.StringResource
import eu.kanade.tachiyomi.util.system.toast
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import mihon.app.di.appGraph
import runiyomi.account.AccountRefusal
import runiyomi.account.ErrorText
import runiyomi.brand.RuniyomiCube
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** What is typed and chosen about a crash, in the pop-up and on the page right after it. */
@Stable
internal class CrashForm(private val crashes: Crashes, private val scope: CoroutineScope) {
    var text by mutableStateOf("")
    private val wasAlways = crashes.sending.get() == CrashSending.ALWAYS
    var isAlways by mutableStateOf(wasAlways)
    var isBusy by mutableStateOf(false)
        private set
    var error by mutableStateOf<StringResource?>(null)
        private set

    fun send(crash: Crash, onSent: () -> Unit) {
        isBusy = true
        error = null
        scope.launch {
            try {
                crashes.send(crash, text)
                if (isAlways != wasAlways) crashes.sending.set(if (isAlways) CrashSending.ALWAYS else CrashSending.ASK)
                onSent()
            } catch (e: AccountRefusal) {
                error = problemError(e.reason)
            } catch (_: IOException) {
                error = problemError("offline")
            } finally {
                isBusy = false
            }
        }
    }
}

@Composable
internal fun rememberCrashForm(): CrashForm {
    val crashes = LocalContext.current.appGraph.crashes
    val scope = rememberCoroutineScope()
    return remember { CrashForm(crashes, scope) }
}

/** Asks whether to send what is known about the last crash. It stays until someone decides, or goes back to be asked the next time. */
@Composable
fun CrashDialog(crash: Crash) {
    val context = LocalContext.current
    val crashes = context.appGraph.crashes
    val form = rememberCrashForm()
    AlertDialog(
        onDismissRequest = { if (!form.isBusy) crashes.later() },
        properties = DialogProperties(dismissOnClickOutside = false),
        icon = { RuniyomiCube(Modifier.heightIn(max = 48.dp)) },
        title = { Text(stringResource(crash.what.title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(if (crash.what == CrashKind.MEMORY) MR.strings.memory_text else MR.strings.crash_text))
                CrashFields(form, crash)
            }
        },
        confirmButton = {
            Button(onClick = { form.send(crash) { context.toast(MR.strings.problem_sent) } }, enabled = !form.isBusy) { Text(stringResource(MR.strings.crash_send)) }
        },
        dismissButton = {
            TextButton(onClick = crashes::skip, enabled = !form.isBusy) { Text(stringResource(MR.strings.crash_dont)) }
        },
    )
}

private val CrashKind.title: StringResource get() = when (this) {
    CrashKind.CRASH, CrashKind.NATIVE -> MR.strings.crash_title
    CrashKind.FREEZE -> MR.strings.freeze_title
    CrashKind.MEMORY -> MR.strings.memory_title
}

/** The message, what goes along, and whether to ask again. */
@Composable
internal fun ColumnScope.CrashFields(form: CrashForm, crash: Crash) {
    var isShown by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value = form.text,
        onValueChange = { form.text = it.take(Crashes.LONGEST) },
        label = { Text(stringResource(MR.strings.crash_message)) },
        textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Content),
        minLines = 2,
        maxLines = 5,
        modifier = Modifier.fillMaxWidth(),
    )
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(form.isAlways, role = Role.Checkbox) { form.isAlways = it },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Checkbox(checked = form.isAlways, onCheckedChange = null)
        Text(stringResource(MR.strings.crash_always), style = MaterialTheme.typography.bodyMedium)
    }
    ErrorText(form.error)
    Column(Modifier.animateContentSize()) {
        val about = crash.about
        Text(
            stringResource(MR.strings.crash_goes_along, listOfNotNull("Runiyomi ${about["version"].orEmpty()}", about["phone"], about["android"]?.let { "Android $it" }).joinToString(", ")),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = { isShown = !isShown }, modifier = Modifier.align(Alignment.Start)) {
            Text(stringResource(if (isShown) MR.strings.crash_hide_log else MR.strings.crash_show_log))
        }
        if (isShown) {
            SelectionContainer {
                Text(
                    listOf(about.entries.joinToString("\n") { "${it.key}: ${it.value}" }, crash.log, crash.steps).filter { it.isNotBlank() }.joinToString("\n\n"),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
                    softWrap = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .horizontalScroll(rememberScrollState())
                        .padding(8.dp),
                )
            }
        }
    }
}
