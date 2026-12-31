package eu.kanade.presentation.browse

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.browse.components.BaseSourceItem
import eu.kanade.tachiyomi.ui.browse.source.SourcesViewModel
import eu.kanade.tachiyomi.ui.browse.source.browse.BrowseSourceViewModel.Listing
import eu.kanade.tachiyomi.util.system.LocaleHelper
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Keep
import mihon.icons.materialsymbols.roundedfilled.Keep
import runiyomi.layout.AppLayout
import runiyomi.layout.BrowseHeader
import runiyomi.layout.LocalAppLayout
import runiyomi.layout.SourceTiles
import runiyomi.layout.sourcesPerRow
import tachiyomi.domain.source.model.Pin
import tachiyomi.domain.source.model.Source
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.ScrollbarLazyColumn
import tachiyomi.presentation.core.components.material.SECONDARY_ALPHA
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.components.material.topSmallPaddingValues
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.theme.header
import tachiyomi.presentation.core.util.plus
import tachiyomi.source.local.isLocal

@Composable
fun SourcesScreen(
    state: SourcesViewModel.State,
    contentPadding: PaddingValues,
    onClickItem: (Source, Listing) -> Unit,
    onClickPin: (Source) -> Unit,
    onLongClickItem: (Source) -> Unit,
) {
    when {
        state.isLoading -> LoadingScreen(Modifier.padding(contentPadding))
        state.isEmpty -> EmptyScreen(
            stringRes = MR.strings.source_empty_screen,
            modifier = Modifier.padding(contentPadding),
        )
        LocalAppLayout.current.sourcesPerRow > 1 -> SourceTilesList(
            state = state,
            contentPadding = contentPadding,
            onClickItem = onClickItem,
            onClickPin = onClickPin,
            onLongClickItem = onLongClickItem,
        )
        else -> {
            ScrollbarLazyColumn(
                contentPadding = contentPadding + topSmallPaddingValues,
            ) {
                items(
                    items = state.items,
                    contentType = {
                        when (it) {
                            is SourceUiModel.Header -> "header"
                            is SourceUiModel.Item -> "item"
                        }
                    },
                    key = {
                        when (it) {
                            is SourceUiModel.Header -> it.hashCode()
                            is SourceUiModel.Item -> "source-${it.source.key()}"
                        }
                    },
                ) { model ->
                    when (model) {
                        is SourceUiModel.Header -> {
                            SourceHeader(
                                modifier = Modifier.animateItem(),
                                language = model.language,
                            )
                        }
                        is SourceUiModel.Item -> SourceItem(
                            modifier = Modifier.animateItem(),
                            source = model.source,
                            onClickItem = onClickItem,
                            onLongClickItem = onLongClickItem,
                            onClickPin = onClickPin,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceTilesList(
    state: SourcesViewModel.State,
    contentPadding: PaddingValues,
    onClickItem: (Source, Listing) -> Unit,
    onClickPin: (Source) -> Unit,
    onLongClickItem: (Source) -> Unit,
) {
    val context = LocalContext.current
    val layout = LocalAppLayout.current
    val rows = remember(state.items, layout) { state.items.inRows(layout.sourcesPerRow) }
    ScrollbarLazyColumn(contentPadding = contentPadding + topSmallPaddingValues) {
        items(
            items = rows,
            contentType = { if (it.sources.isEmpty()) "header" else "tiles" },
            key = { row -> row.header ?: row.sources.joinToString { it.key() } },
        ) { row ->
            if (row.header != null) {
                SourceHeader(row.header, Modifier.animateItem())
                return@items
            }
            // One that is left over takes no more room than in a list. On the shelf there's just room for more
            if (row.sources.size == 1 && layout != AppLayout.SHELF) {
                SourceItem(row.sources.single(), onClickItem, onLongClickItem, onClickPin, Modifier.animateItem())
                return@items
            }
            SourceTiles(
                layout = layout,
                sources = row.sources,
                language = { LocaleHelper.getSourceDisplayName(it.lang, context) },
                onClick = { onClickItem(it, Listing.Popular) },
                onLongClick = onLongClickItem,
                latest = { LatestButton(it, onClickItem) },
                pin = { SourcePinButton(Pin.Pinned in it.pin) { onClickPin(it) } },
                modifier = Modifier.animateItem(),
            )
        }
    }
}

private class SourceRow(val header: String?, val sources: List<Source>)

private fun List<SourceUiModel>.inRows(perRow: Int): List<SourceRow> = buildList {
    val row = mutableListOf<Source>()
    fun endRow() {
        if (row.isNotEmpty()) add(SourceRow(null, row.toList()))
        row.clear()
    }
    for (model in this@inRows) {
        when (model) {
            is SourceUiModel.Header -> {
                endRow()
                add(SourceRow(model.language, emptyList()))
            }
            is SourceUiModel.Item -> {
                row += model.source
                if (row.size == perRow) endRow()
            }
        }
    }
    endRow()
}

@Composable
private fun SourceHeader(
    language: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val layout = LocalAppLayout.current
    if (!layout.isClassic) {
        BrowseHeader(layout, LocaleHelper.getSourceDisplayName(language, context), modifier)
        return
    }
    Text(
        text = LocaleHelper.getSourceDisplayName(language, context),
        modifier = modifier
            .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small),
        style = MaterialTheme.typography.header,
    )
}

@Composable
private fun SourceItem(
    source: Source,
    onClickItem: (Source, Listing) -> Unit,
    onLongClickItem: (Source) -> Unit,
    onClickPin: (Source) -> Unit,
    modifier: Modifier = Modifier,
) {
    BaseSourceItem(
        modifier = modifier,
        source = source,
        onClickItem = { onClickItem(source, Listing.Popular) },
        onLongClickItem = { onLongClickItem(source) },
        action = {
            LatestButton(source, onClickItem)
            SourcePinButton(
                isPinned = Pin.Pinned in source.pin,
                onClick = { onClickPin(source) },
            )
        },
    )
}

@Composable
private fun LatestButton(source: Source, onClickItem: (Source, Listing) -> Unit) {
    if (!source.supportsLatest) return
    TextButton(onClick = { onClickItem(source, Listing.Latest) }) {
        Text(
            text = stringResource(MR.strings.latest),
            style = LocalTextStyle.current.copy(
                color = MaterialTheme.colorScheme.primary,
            ),
        )
    }
}

@Composable
private fun SourcePinButton(
    isPinned: Boolean,
    onClick: () -> Unit,
) {
    val icon = if (isPinned) MaterialSymbols.RoundedFilled.Keep else MaterialSymbols.Rounded.Keep
    val tint = if (isPinned) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onBackground.copy(
            alpha = SECONDARY_ALPHA,
        )
    }
    val description = if (isPinned) MR.strings.action_unpin else MR.strings.action_pin
    IconButton(onClick = onClick) {
        Icon(
            imageVector = icon,
            tint = tint,
            contentDescription = stringResource(description),
        )
    }
}

@Composable
fun SourceOptionsDialog(
    source: Source,
    onClickPin: () -> Unit,
    onClickDisable: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        title = {
            Text(text = source.visualName)
        },
        text = {
            Column {
                val textId = if (Pin.Pinned in source.pin) MR.strings.action_unpin else MR.strings.action_pin
                Text(
                    text = stringResource(textId),
                    modifier = Modifier
                        .clickable(onClick = onClickPin)
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                )
                if (!source.isLocal()) {
                    Text(
                        text = stringResource(MR.strings.action_disable),
                        modifier = Modifier
                            .clickable(onClick = onClickDisable)
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                    )
                }
            }
        },
        onDismissRequest = onDismiss,
        confirmButton = {},
    )
}

sealed interface SourceUiModel {
    data class Item(val source: Source) : SourceUiModel
    data class Header(val language: String) : SourceUiModel
}
