package runiyomi.player

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AdaptiveSheet
import mihon.app.di.appGraph
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.DeleteForever
import runiyomi.moment.CubeMoments
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource

/** What kind of file is playing, and what can be done with it. */
@Composable
internal fun VideoSheet(state: PlayerViewModel.State, viewModel: PlayerViewModel, onDismissRequest: () -> Unit) {
    val context = LocalContext.current
    val details by produceState<VideoDetails?>(null, state.current?.key, state.duration, state.ratio) {
        value = viewModel.readDetails()
    }
    var isAsking by rememberSaveable { mutableStateOf(false) }

    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
            val shown = details ?: VideoDetails(state.current?.fileName?.ifEmpty { null })
            SelectionContainer {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = shown.name ?: state.title,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                    if (shown.size > 0) {
                        Detail(stringResource(MR.strings.video_size), Formatter.formatFileSize(context, shown.size))
                    }
                    if (shown.seconds > 0) {
                        Detail(stringResource(MR.strings.video_length), formatTime(shown.seconds))
                    }
                    if (shown.width > 0 && shown.height > 0) {
                        Detail(stringResource(MR.strings.video_resolution), "${shown.width} × ${shown.height}")
                    }
                    shown.type?.let { Detail(stringResource(MR.strings.video_type), it) }
                    shown.folder?.let {
                        Detail(
                            stringResource(MR.strings.local_filter_folder),
                            it.ifEmpty { stringResource(MR.strings.local_internal_storage) },
                        )
                    }
                    if (shown.modified > 0) {
                        Detail(
                            stringResource(MR.strings.video_date),
                            DateUtils.formatDateTime(
                                context,
                                shown.modified,
                                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME,
                            ),
                        )
                    }
                }
            }
            if (state.canRemove) {
                HorizontalDivider(modifier = Modifier.padding(top = 10.dp))
                Action(
                    icon = MaterialSymbols.Rounded.Delete,
                    title = stringResource(MR.strings.video_to_trash),
                    summary = trashSummary(state.isOnPhone),
                ) {
                    onDismissRequest()
                    viewModel.remove(toTrash = true)
                }
                Action(
                    icon = MaterialSymbols.Rounded.DeleteForever,
                    title = stringResource(MR.strings.trash_delete_forever),
                    summary = stringResource(MR.strings.video_delete_forever_summary),
                    color = MaterialTheme.colorScheme.error,
                ) {
                    isAsking = true
                }
            }
        }
    }

    if (isAsking) {
        DeleteForeverDialog(
            name = details?.name ?: state.title,
            onDismissRequest = { isAsking = false },
            onConfirm = {
                isAsking = false
                onDismissRequest()
                viewModel.remove(toTrash = false)
            },
        )
    }
}

@Composable
private fun trashSummary(isOnPhone: Boolean): String {
    val context = LocalContext.current
    val days = remember { context.appGraph.trashPreferences.keepDays.get() }
    return when {
        isOnPhone -> stringResource(MR.strings.video_to_phone_trash_summary)
        days > 0 -> pluralStringResource(MR.plurals.local_delete_to_trash, days, days)
        else -> stringResource(MR.strings.local_delete_to_trash_forever)
    }
}

@Composable
private fun Detail(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = label,
            modifier = Modifier.width(104.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text = value, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Action(
    icon: ImageVector,
    title: String,
    summary: String,
    color: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    ListItem(
        headlineContent = { Text(title, color = color) },
        supportingContent = { Text(summary) },
        leadingContent = { Icon(icon, contentDescription = null, tint = color) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun DeleteForeverDialog(name: String, onDismissRequest: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        icon = CubeMoments.warningIcon(),
        title = { Text(stringResource(MR.strings.local_delete_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(name)
                Text(
                    text = stringResource(MR.strings.video_delete_forever_warning),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) { Text(stringResource(MR.strings.action_cancel)) }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(MR.strings.trash_delete_forever), color = MaterialTheme.colorScheme.error)
            }
        },
    )
}
