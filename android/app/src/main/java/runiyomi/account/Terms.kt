package runiyomi.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import tachiyomi.core.common.Constants
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** The terms and the privacy page, in the app's language. */
@Composable
internal fun TermsLinks(modifier: Modifier = Modifier) {
    val uriHandler = LocalUriHandler.current
    FlowRow(modifier) {
        for ((title, page) in listOf(MR.strings.terms_read to "terms", MR.strings.account_privacy to "privacy")) {
            TextButton(onClick = { uriHandler.openUri("${Constants.URL_WEBSITE}/$page/?lang=${websiteLanguage()}") }) {
                Text(stringResource(title))
            }
        }
    }
}

/** Accepting the terms for an account, once. */
@Composable
internal fun ColumnScope.AcceptTerms(error: StringResource?, isBusy: Boolean, onAccept: () -> Unit) {
    var isTicked by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = isTicked, role = Role.Checkbox) { isTicked = it }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Checkbox(checked = isTicked, onCheckedChange = null)
        Text(stringResource(MR.strings.terms_tick))
    }
    TermsLinks(Modifier.align(Alignment.CenterHorizontally))
    ErrorText(error)
    BusyButton(MR.strings.terms_continue, isBusy, enabled = isTicked, onClick = onAccept)
}
