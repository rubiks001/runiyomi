package runiyomi.combine

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.presentation.manga.components.MangaCover
import mihon.app.di.appGraph
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.ArrowDownward
import mihon.icons.materialsymbols.rounded.ArrowUpward
import mihon.icons.materialsymbols.rounded.LinkOff
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.CheckboxItem
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

/**
 * Lets the user choose which manga are shown as one, in which order their chapters are preferred, and which one gives the
 * title and cover.
 *
 * @param onOpen shows one of them on its own.
 */
@Composable
fun CombineSheet(
    members: List<Manga>,
    main: Manga,
    onDismissRequest: () -> Unit,
    onConfirm: (CombineChoice) -> Unit,
    onOpen: ((Manga) -> Unit)? = null,
) {
    val graph = LocalContext.current.appGraph
    val isCombined = remember { graph.combinedManga.find(main.key)?.members.orEmpty().containsAll(members.map { it.key }) }
    var chosen by remember { mutableStateOf(members) }
    var chosenMain by remember { mutableStateOf(main) }

    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(vertical = MaterialTheme.padding.large),
        ) {
            val horizontal = Modifier.padding(horizontal = MaterialTheme.padding.large)
            Text(
                text = stringResource(if (isCombined) MR.strings.combined_sources else MR.strings.combine_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = horizontal,
            )
            Text(
                text = stringResource(MR.strings.combine_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = horizontal.padding(top = MaterialTheme.padding.small, bottom = MaterialTheme.padding.medium),
            )

            chosen.forEachIndexed { index, manga ->
                val source by produceState("", manga.source) { value = graph.sourceManager.getOrStub(manga.source).name }
                MemberRow(
                    manga = manga,
                    source = source,
                    isMain = manga.id == chosenMain.id,
                    onSetMain = { chosenMain = manga },
                    onMoveUp = { chosen = chosen.move(index, index - 1) }.takeIf { index > 0 },
                    onMoveDown = { chosen = chosen.move(index, index + 1) }.takeIf { index < chosen.lastIndex },
                    onRemove = {
                        chosen = chosen - manga
                        if (chosenMain.id == manga.id) chosenMain = chosen.first()
                    }.takeIf { chosen.size > 1 },
                    onOpen = onOpen?.let { open ->
                        {
                            onDismissRequest()
                            open(manga)
                        }
                    },
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = MaterialTheme.padding.small))
            CheckboxItem(
                label = stringResource(MR.strings.combine_once),
                pref = graph.libraryPreferences.combinedChaptersOnce,
            )

            Row(
                modifier = horizontal
                    .fillMaxWidth()
                    .padding(top = MaterialTheme.padding.small),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small, Alignment.End),
            ) {
                val separate = { manga: List<Manga> ->
                    onDismissRequest()
                    onConfirm(CombineChoice(manga, chosenMain, separated = members - manga.toSet()))
                }
                TextButton(onClick = if (isCombined) ({ separate(emptyList()) }) else onDismissRequest) {
                    Text(stringResource(if (isCombined) MR.strings.combine_separate_all else MR.strings.action_cancel))
                }
                Button(onClick = { separate(chosen) }, enabled = isCombined || chosen.size > 1) {
                    Text(stringResource(if (isCombined) MR.strings.action_save else MR.strings.combine))
                }
            }
        }
    }
}

@Composable
private fun MemberRow(
    manga: Manga,
    source: String,
    isMain: Boolean,
    onSetMain: () -> Unit,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
    onRemove: (() -> Unit)?,
    onOpen: (() -> Unit)?,
) {
    val useAsMain = stringResource(MR.strings.combine_use_title)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen ?: onSetMain)
            .padding(horizontal = MaterialTheme.padding.small, vertical = MaterialTheme.padding.extraSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = isMain,
            onClick = onSetMain,
            modifier = Modifier.semantics { contentDescription = useAsMain },
        )
        MangaCover.Book(data = manga, modifier = Modifier.width(40.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = MaterialTheme.padding.medium),
        ) {
            Text(
                text = manga.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (isMain) "$source • ${stringResource(MR.strings.combine_is_main)}" else source,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = { onMoveUp?.invoke() }, enabled = onMoveUp != null) {
            Icon(MaterialSymbols.Rounded.ArrowUpward, stringResource(MR.strings.combine_move_up))
        }
        IconButton(onClick = { onMoveDown?.invoke() }, enabled = onMoveDown != null) {
            Icon(MaterialSymbols.Rounded.ArrowDownward, stringResource(MR.strings.combine_move_down))
        }
        IconButton(onClick = { onRemove?.invoke() }, enabled = onRemove != null) {
            Icon(MaterialSymbols.Rounded.LinkOff, stringResource(MR.strings.combine_separate))
        }
    }
}

private fun <T> List<T>.move(from: Int, to: Int): List<T> = toMutableList().apply { add(to, removeAt(from)) }
