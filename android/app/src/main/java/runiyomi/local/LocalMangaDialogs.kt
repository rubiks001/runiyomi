package runiyomi.local

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import mihon.app.di.appGraph
import runiyomi.moment.CubeMoments
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource

/** Warns that the real files are deleted, or says that they go to the trash. [message] says which ones. */
@Composable
fun DeleteLocalFilesDialog(
    message: String,
    onDismissRequest: () -> Unit,
    onConfirm: () -> Unit,
) {
    val context = LocalContext.current
    val trashPreferences = remember { context.appGraph.trashPreferences }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        icon = CubeMoments.warningIcon(),
        title = { Text(stringResource(MR.strings.local_delete_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(message)
                if (trashPreferences.isEnabled.get()) {
                    val days = trashPreferences.keepDays.get()
                    Text(
                        if (days > 0) {
                            pluralStringResource(MR.plurals.local_delete_to_trash, days, days)
                        } else {
                            stringResource(MR.strings.local_delete_to_trash_forever)
                        },
                    )
                } else {
                    Text(
                        text = stringResource(MR.strings.local_delete_warning),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) { Text(stringResource(MR.strings.action_cancel)) }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismissRequest()
                    onConfirm()
                },
            ) {
                Text(stringResource(MR.strings.action_delete), color = MaterialTheme.colorScheme.error)
            }
        },
    )
}

@Composable
fun RenameLocalChapterDialog(
    currentName: String,
    onDismissRequest: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(MR.strings.local_rename_chapter)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(MR.strings.local_rename_chapter_summary))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) { Text(stringResource(MR.strings.action_cancel)) }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && name != currentName,
                onClick = {
                    onDismissRequest()
                    onConfirm(name)
                },
            ) {
                Text(stringResource(MR.strings.action_ok))
            }
        },
    )
}

@Composable
fun EditLocalMangaDialog(
    manga: Manga,
    onDismissRequest: () -> Unit,
    onConfirm: (LocalMangaDetails) -> Unit,
) {
    var title by rememberSaveable { mutableStateOf(manga.title) }
    var author by rememberSaveable { mutableStateOf(manga.author.orEmpty()) }
    var artist by rememberSaveable { mutableStateOf(manga.artist.orEmpty()) }
    var genres by rememberSaveable { mutableStateOf(manga.genre.orEmpty().joinToString()) }
    var description by rememberSaveable { mutableStateOf(manga.description.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(MR.strings.local_edit_details)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(MR.strings.title)) })
                OutlinedTextField(author, { author = it }, label = { Text(stringResource(MR.strings.local_author)) })
                OutlinedTextField(artist, { artist = it }, label = { Text(stringResource(MR.strings.local_artist)) })
                OutlinedTextField(genres, { genres = it }, label = { Text(stringResource(MR.strings.local_genres)) })
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(stringResource(MR.strings.local_description)) },
                    minLines = 3,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) { Text(stringResource(MR.strings.action_cancel)) }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank(),
                onClick = {
                    onDismissRequest()
                    onConfirm(LocalMangaDetails(title, author, artist, description, genres))
                },
            ) {
                Text(stringResource(MR.strings.action_save))
            }
        },
    )
}
