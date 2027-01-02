package eu.kanade.presentation.crash

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.theme.TachiyomiPreviewTheme
import kotlinx.coroutines.launch
import mihon.app.di.appGraph
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.BugReport
import runiyomi.problem.CrashFields
import runiyomi.problem.rememberCrashForm
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.InfoScreen

@Composable
fun CrashScreen(
    exception: Throwable?,
    onRestartClick: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val crashLogUtil = remember { context.appGraph.crashLogUtil }
    val crash = remember { context.appGraph.crashes.last() }
    val form = rememberCrashForm()
    var isSent by rememberSaveable { mutableStateOf(false) }

    val restart = {
        // It was asked about here
        context.appGraph.crashes.passedBy()
        onRestartClick()
    }
    val canSend = crash != null && !isSent

    InfoScreen(
        icon = MaterialSymbols.Rounded.BugReport,
        headingText = stringResource(MR.strings.crash_screen_title),
        subtitleText = if (isSent) stringResource(MR.strings.problem_sent) else stringResource(MR.strings.crash_screen_description, stringResource(MR.strings.app_name)),
        acceptText = stringResource(if (canSend) MR.strings.problem_send_crash else MR.strings.crash_screen_restart_application),
        canAccept = !form.isBusy,
        onAcceptClick = { if (crash != null && !isSent) form.send(crash) { isSent = true } else restart() },
        rejectText = if (canSend) stringResource(MR.strings.crash_screen_restart_application) else null,
        onRejectClick = restart,
    ) {
        if (crash != null) {
            // What is sent can be seen here too
            if (!isSent) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { CrashFields(form, crash) }
        } else {
            Text(
                text = exception?.stackTraceToString().orEmpty(),
                modifier = Modifier
                    .padding(vertical = MaterialTheme.padding.small)
                    .clip(MaterialTheme.shapes.small)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(all = MaterialTheme.padding.small),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = { scope.launch { crashLogUtil.dumpLogs(exception) } }) {
            Text(stringResource(MR.strings.pref_dump_crash_logs))
        }
    }
}

@PreviewLightDark
@Composable
private fun CrashScreenPreview() {
    TachiyomiPreviewTheme {
        CrashScreen(exception = RuntimeException("Dummy")) {}
    }
}
