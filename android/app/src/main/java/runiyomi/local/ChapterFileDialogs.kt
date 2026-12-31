package runiyomi.local

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.util.formatChapterNumber
import mihon.app.di.appGraph
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.source.local.io.LocalMangaUrl

@Composable
fun ConvertChaptersDialog(
    chapters: List<Chapter>,
    onDismissRequest: () -> Unit,
    onConfirm: (ChapterFormat) -> Unit,
) {
    // To the other one, if all of them are the same now
    var format by rememberSaveable {
        mutableStateOf(
            if (chapters.all { it.url.endsWith(".cbz", ignoreCase = true) }) ChapterFormat.FOLDER else ChapterFormat.ARCHIVE,
        )
    }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(MR.strings.convert_chapters)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FormatChoice(format, onSelect = { format = it })
                Text(stringResource(MR.strings.convert_chapters_message) + " " + originalsNote())
                if (chapters.any { it.isBook }) Text(stringResource(MR.strings.convert_chapters_books))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) { Text(stringResource(MR.strings.action_cancel)) }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismissRequest()
                    onConfirm(format)
                },
            ) {
                Text(stringResource(MR.strings.convert_chapters))
            }
        },
    )
}

/** @param chapters the first one comes first. */
@Composable
fun MergeChaptersDialog(
    chapters: List<Chapter>,
    onDismissRequest: () -> Unit,
    onConfirm: (name: String, format: ChapterFormat) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(mergedName(chapters)) }
    var format by rememberSaveable {
        mutableStateOf(if (chapters.any { it.isArchive }) ChapterFormat.ARCHIVE else ChapterFormat.FOLDER)
    }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(MR.strings.merge_chapters)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(MR.strings.merge_chapters_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Column {
                    Text(stringResource(MR.strings.merge_chapters_order), style = MaterialTheme.typography.titleSmall)
                    Column(Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState())) {
                        chapters.forEachIndexed { index, chapter ->
                            Text("${index + 1}. ${chapter.name}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                FormatChoice(format, onSelect = { format = it })
                Text(stringResource(MR.strings.merge_chapters_pages_only))
                Text(stringResource(MR.strings.convert_chapters_message) + " " + originalsNote())
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) { Text(stringResource(MR.strings.action_cancel)) }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    onDismissRequest()
                    onConfirm(name, format)
                },
            ) {
                Text(stringResource(MR.strings.action_ok))
            }
        },
    )
}

/** @param progress from 0 to 1. */
@Composable
fun WritingChaptersDialog(progress: Float, onDismissRequest: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(MR.strings.writing_chapters)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Text(stringResource(MR.strings.writing_chapters_message))
            }
        },
        confirmButton = {
            TextButton(onClick = onDismissRequest) { Text(stringResource(MR.strings.action_close)) }
        },
    )
}

@Composable
private fun FormatChoice(selected: ChapterFormat, onSelect: (ChapterFormat) -> Unit) {
    Column(Modifier.selectableGroup()) {
        ChapterFormat.entries.forEach { format ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .selectable(selected = format == selected, role = Role.RadioButton, onClick = { onSelect(format) })
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = format == selected, onClick = null)
                Column {
                    Text(stringResource(format.label), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = stringResource(format.summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun originalsNote(): String {
    val context = LocalContext.current
    val trashPreferences = remember { context.appGraph.trashPreferences }
    return stringResource(
        if (trashPreferences.isEnabled.get()) MR.strings.convert_originals_trash else MR.strings.convert_originals_deleted,
    )
}

private val ChapterFormat.label
    get() = when (this) {
        ChapterFormat.ARCHIVE -> MR.strings.convert_format_archive
        ChapterFormat.FOLDER -> MR.strings.convert_format_folder
    }

private val ChapterFormat.summary
    get() = when (this) {
        ChapterFormat.ARCHIVE -> MR.strings.convert_format_archive_summary
        ChapterFormat.FOLDER -> MR.strings.convert_format_folder_summary
    }

/** Chapter 4–6 for chapters that are called Chapter 4, Chapter 5 and Chapter 6, or else the name of the first one. */
internal fun mergedName(chapters: List<Chapter>): String {
    val first = chapters.first()
    val last = chapters.last()
    val isRange = first.isRecognizedNumber && last.chapterNumber > first.chapterNumber &&
        first.name.endsWith(formatChapterNumber(first.chapterNumber))
    // A long dash, as a short one would make it chapter 4.6
    return if (isRange) "${first.name}–${formatChapterNumber(last.chapterNumber)}" else first.name
}

private val Chapter.isBook get() = url.endsWith(".epub", ignoreCase = true)

private val Chapter.isArchive
    get() = !url.endsWith("/${LocalMangaUrl.LOOSE_PAGES}") &&
        url.substringAfterLast('.', "").lowercase() in setOf("cbz", "zip", "cbr", "rar", "cb7", "7z", "cbt", "tar")
