package eu.kanade.presentation.more.onboarding

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import mihon.app.di.appGraph
import runiyomi.layout.LayoutPicker
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

internal class LayoutStep : OnboardingStep {

    override val isComplete: Boolean = true

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val preference = remember { context.appGraph.uiPreferences.appLayout }
        val layout by preference.collectAsState()

        Column(Modifier.padding(vertical = 16.dp)) {
            Text(
                text = stringResource(MR.strings.onboarding_layout),
                modifier = Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = stringResource(MR.strings.onboarding_layout_summary),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            LayoutPicker(value = layout, onItemClick = preference::set)
        }
    }
}
