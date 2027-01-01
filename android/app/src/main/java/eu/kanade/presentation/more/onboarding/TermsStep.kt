package eu.kanade.presentation.more.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.AccountCircle
import mihon.icons.materialsymbols.rounded.Explore
import mihon.icons.materialsymbols.rounded.Info
import runiyomi.account.TermsLinks
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** The first thing someone new sees. The button below it accepts the terms. */
internal class TermsStep : OnboardingStep {

    override val isComplete: Boolean = true

    @Composable
    override fun Content() {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(MR.strings.terms_start_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            listOf(
                MaterialSymbols.Rounded.Explore to MR.strings.terms_start_sources,
                MaterialSymbols.Rounded.Info to MR.strings.terms_start_right,
                MaterialSymbols.Rounded.AccountCircle to MR.strings.terms_start_account,
            ).forEach { (icon, text) ->
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(stringResource(text))
                }
            }
            TermsLinks()
        }
    }
}
