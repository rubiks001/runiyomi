package runiyomi.account

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import eu.kanade.presentation.util.relativeTimeSpanString
import mihon.app.di.appGraph
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

/** One line about the account, for the More page. */
@Composable
fun accountSummary(): String {
    val context = LocalContext.current
    val preferences = remember { context.appGraph.accountPreferences }
    val token by preferences.token.collectAsState()
    val problem by preferences.problem.collectAsState()
    val wasSignedOut by preferences.wasSignedOut.collectAsState()
    val lastSync by preferences.lastSync.collectAsState()
    return when {
        wasSignedOut -> stringResource(MR.strings.account_was_signed_out)
        token.isEmpty() -> stringResource(MR.strings.account_summary)
        problem.isNotEmpty() -> stringResource(AccountViewModel.problemText(problem) ?: MR.strings.account_ask_waiting)
        lastSync == 0L -> stringResource(MR.strings.account_never_synced)
        else -> stringResource(MR.strings.account_last_sync, relativeTimeSpanString(lastSync))
    }
}
