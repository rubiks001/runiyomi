package runiyomi.originals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.launch
import mihon.app.di.appGraph
import runiyomi.account.AccountRefusal
import runiyomi.account.AccountViewModel
import runiyomi.account.ErrorText
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import java.io.IOException

/** What can be wrong with a manga, as in site/originals.js. */
val REPORT_REASONS = listOf(
    "copied" to MR.strings.originals_copied,
    "minors" to MR.strings.originals_minors,
    "people" to MR.strings.originals_people,
    "label" to MR.strings.originals_label,
    "hate" to MR.strings.originals_hate,
    "other" to MR.strings.originals_other,
)

@Composable
fun ReportDialog(mangaUrl: String, onDismissRequest: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reason by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var isBusy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<StringResource?>(null) }

    fun send() {
        scope.launch {
            isBusy = true
            error = null
            try {
                context.appGraph.originalsSource.report(mangaUrl, reason, note)
                context.toast(MR.strings.originals_thanks)
                onDismissRequest()
            } catch (e: AccountRefusal) {
                error = if (e.reason == "unknown") MR.strings.originals_gone else AccountViewModel.errorText(e.reason)
            } catch (_: IOException) {
                error = MR.strings.account_problem_offline_now
            } finally {
                isBusy = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(MR.strings.originals_report)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.selectableGroup()) {
                    REPORT_REASONS.forEach { (id, text) ->
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = reason == id, role = Role.RadioButton) { reason = id },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RadioButton(selected = reason == id, onClick = null)
                            Text(stringResource(text))
                        }
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(500) },
                    textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Content),
                    label = { Text(stringResource(MR.strings.originals_note)) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(MR.strings.originals_nobody), style = MaterialTheme.typography.bodySmall)
                ErrorText(error)
            }
        },
        confirmButton = { TextButton(onClick = ::send, enabled = reason.isNotEmpty() && !isBusy) { Text(stringResource(MR.strings.originals_send)) } },
        dismissButton = { TextButton(onClick = onDismissRequest) { Text(stringResource(MR.strings.action_cancel)) } },
    )
}
