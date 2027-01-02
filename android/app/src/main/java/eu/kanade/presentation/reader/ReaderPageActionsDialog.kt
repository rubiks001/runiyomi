package eu.kanade.presentation.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AdaptiveSheet
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.ContentCopy
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.Link
import mihon.icons.materialsymbols.rounded.LinkOff
import mihon.icons.materialsymbols.rounded.Photo
import mihon.icons.materialsymbols.rounded.Save
import mihon.icons.materialsymbols.rounded.Share
import mihon.icons.materialsymbols.rounded.Translate
import runiyomi.local.DeleteLocalFilesDialog
import runiyomi.pages.JoinLayout
import runiyomi.pages.JoinPagesDialog
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.ActionButton
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun ReaderPageActionsDialog(
    onDismissRequest: () -> Unit,
    isVideo: Boolean,
    onSetAsCover: () -> Unit,
    onShare: (Boolean) -> Unit,
    onSave: () -> Unit,
    onDelete: (() -> Unit)?,
    onJoin: ((JoinLayout) -> Unit)?,
    onSeparate: (() -> Unit)?,
    onText: () -> Unit,
) {
    var showSetCoverDialog by remember { mutableStateOf(false) }
    var showJoinDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column {
            Row(
                modifier = Modifier.padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
            ) {
                if (!isVideo) {
                    ActionButton(
                        modifier = Modifier.weight(1f),
                        title = stringResource(MR.strings.set_as_cover),
                        icon = MaterialSymbols.Rounded.Photo,
                        onClick = { showSetCoverDialog = true },
                    )
                    ActionButton(
                        modifier = Modifier.weight(1f),
                        title = stringResource(MR.strings.copy),
                        icon = MaterialSymbols.Rounded.ContentCopy,
                        onClick = {
                            onShare(true)
                            onDismissRequest()
                        },
                    )
                }
                ActionButton(
                    modifier = Modifier.weight(1f),
                    title = stringResource(MR.strings.action_share),
                    icon = MaterialSymbols.Rounded.Share,
                    onClick = {
                        onShare(false)
                        onDismissRequest()
                    },
                )
                if (!isVideo) {
                    ActionButton(
                        modifier = Modifier.weight(1f),
                        title = stringResource(MR.strings.action_save),
                        icon = MaterialSymbols.Rounded.Save,
                        onClick = {
                            onSave()
                            onDismissRequest()
                        },
                    )
                }
                if (onDelete != null) {
                    ActionButton(
                        modifier = Modifier.weight(1f),
                        title = stringResource(MR.strings.local_action_delete_page),
                        icon = MaterialSymbols.Rounded.Delete,
                        onClick = { showDeleteDialog = true },
                    )
                }
            }
            if (!isVideo || onJoin != null || onSeparate != null) {
                Row(
                    modifier = Modifier.padding(bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                ) {
                    if (!isVideo) {
                        ActionButton(
                            modifier = Modifier.weight(1f),
                            title = stringResource(MR.strings.translate_text),
                            icon = MaterialSymbols.Rounded.Translate,
                            onClick = onText,
                        )
                    }
                    if (onJoin != null) {
                        ActionButton(
                            modifier = Modifier.weight(1f),
                            title = stringResource(MR.strings.join_pages_next),
                            icon = MaterialSymbols.Rounded.Link,
                            onClick = { showJoinDialog = true },
                        )
                    }
                    if (onSeparate != null) {
                        ActionButton(
                            modifier = Modifier.weight(1f),
                            title = stringResource(MR.strings.join_pages_separate),
                            icon = MaterialSymbols.Rounded.LinkOff,
                            onClick = {
                                onSeparate()
                                onDismissRequest()
                            },
                        )
                    }
                }
            }
        }
    }

    if (showJoinDialog && onJoin != null) {
        JoinPagesDialog(
            onDismissRequest = { showJoinDialog = false },
            onJoin = {
                onJoin(it)
                onDismissRequest()
            },
        )
    }

    if (showDeleteDialog && onDelete != null) {
        DeleteLocalFilesDialog(
            message = stringResource(if (isVideo) MR.strings.local_delete_video else MR.strings.local_delete_page),
            onDismissRequest = { showDeleteDialog = false },
            onConfirm = {
                onDelete()
                onDismissRequest()
            },
        )
    }

    if (showSetCoverDialog) {
        SetCoverDialog(
            onConfirm = {
                onSetAsCover()
                showSetCoverDialog = false
            },
            onDismiss = { showSetCoverDialog = false },
        )
    }
}

@Composable
private fun SetCoverDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        text = {
            Text(stringResource(MR.strings.confirm_set_image_as_cover))
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(MR.strings.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(MR.strings.action_cancel))
            }
        },
        onDismissRequest = onDismiss,
    )
}
