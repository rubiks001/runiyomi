package runiyomi.layout

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.TriState
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

/** The filters that are used most, one tap away. They are the same ones as in the library's settings. */
@Composable
internal fun QuickFilters(preferences: LibraryPreferences, downloadedOnly: Boolean, modifier: Modifier = Modifier) {
    val isShown by preferences.quickFilters.collectAsState()
    if (!isShown) return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        QuickFilter(MR.strings.quick_filter_on_device, preferences.filterDownloaded, isForced = downloadedOnly)
        QuickFilter(MR.strings.spotlight_new_chapters, preferences.filterNewChapters)
        QuickFilter(MR.strings.completed, preferences.filterCompleted)
    }
}

/** @param isForced it's on because of another setting, and can't be turned off here. */
@Composable
private fun QuickFilter(title: StringResource, preference: Preference<TriState>, isForced: Boolean = false) {
    val state by preference.collectAsState()
    val isOn = isForced || state == TriState.ENABLED_IS
    FilterChip(
        selected = isOn,
        onClick = { preference.set(if (isOn) TriState.DISABLED else TriState.ENABLED_IS) },
        label = { Text(stringResource(title), maxLines = 1) },
        enabled = !isForced,
    )
}
