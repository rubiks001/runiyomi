package eu.kanade.presentation.library

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.icerock.moko.resources.StringResource
import mihon.app.di.appGraph
import runiyomi.moment.CubeMoments
import tachiyomi.core.common.preference.CheckboxState
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.LabeledCheckbox
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun DeleteLibraryMangaDialog(
    containsLocalManga: Boolean,
    containsOnlineManga: Boolean,
    onDismissRequest: () -> Unit,
    onConfirm: (deleteManga: Boolean, deleteChapters: Boolean, deleteLocalFiles: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val localFilesOption = remember {
        if (context.appGraph.trashPreferences.isEnabled.get()) {
            MR.strings.local_delete_files_to_trash_option
        } else {
            MR.strings.local_delete_files_option
        }
    }
    var list by remember {
        mutableStateOf(
            buildList<CheckboxState.State<StringResource>> {
                add(CheckboxState.State.None(MR.strings.manga_from_library))
                if (containsOnlineManga) {
                    add(CheckboxState.State.None(MR.strings.downloaded_chapters))
                }
                if (containsLocalManga) {
                    add(CheckboxState.State.None(localFilesOption))
                }
            },
        )
    }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(text = stringResource(MR.strings.action_cancel))
            }
        },
        confirmButton = {
            TextButton(
                enabled = list.any { it.isChecked },
                onClick = {
                    onDismissRequest()
                    val checked = list.filter { it.isChecked }.map { it.value }
                    onConfirm(
                        MR.strings.manga_from_library in checked,
                        MR.strings.downloaded_chapters in checked,
                        localFilesOption in checked,
                    )
                },
            ) {
                Text(text = stringResource(MR.strings.action_ok))
            }
        },
        icon = CubeMoments.warningIcon(),
        title = {
            Text(text = stringResource(MR.strings.action_remove))
        },
        text = {
            Column {
                list.forEach { state ->
                    LabeledCheckbox(
                        label = stringResource(state.value),
                        checked = state.isChecked,
                        onCheckedChange = {
                            val index = list.indexOf(state)
                            if (index != -1) {
                                val mutableList = list.toMutableList()
                                mutableList[index] = state.next() as CheckboxState.State<StringResource>
                                list = mutableList.toList()
                            }
                        },
                    )
                }
            }
        },
    )
}
