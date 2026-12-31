package runiyomi.saved

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.components.AppBarTitle
import eu.kanade.presentation.components.SearchToolbar
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Check
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.FilterList
import mihon.icons.materialsymbols.rounded.FlipToBack
import mihon.icons.materialsymbols.rounded.Image
import mihon.icons.materialsymbols.rounded.SelectAll
import mihon.icons.materialsymbols.rounded.Share
import runiyomi.brand.CubeScene
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.CheckboxItem
import tachiyomi.presentation.core.components.FastScrollLazyVerticalGrid
import tachiyomi.presentation.core.components.SettingsChipRow
import tachiyomi.presentation.core.components.SliderItem
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.util.collectAsState
import tachiyomi.presentation.core.util.plus

@Composable
fun SavedPagesGrid(
    state: SavedPagesViewModel.State,
    gridState: LazyGridState,
    preferences: SavedPagesPreferences,
    navigateUp: () -> Unit,
    onSearch: (String?) -> Unit,
    onOpen: (SavedPage) -> Unit,
    onToggle: (SavedPage) -> Unit,
    onToggleAll: (List<SavedPage>) -> Unit,
    onInvertSelection: () -> Unit,
    onClearSelection: () -> Unit,
    onShareSelected: () -> Unit,
    onDeleteSelected: () -> Unit,
    onShowOptions: () -> Unit,
    onFindOlder: (() -> Unit)?,
) {
    val columns by preferences.columns.collectAsState()
    val showWholePages by preferences.showWholePages.collectAsState()
    val haptic = LocalHapticFeedback.current
    val isSelecting = state.selection.isNotEmpty()

    Scaffold(
        topBar = { scrollBehavior ->
            if (isSelecting) {
                AppBar(
                    title = null,
                    actionModeCounter = state.selection.size,
                    onCancelActionMode = onClearSelection,
                    actionModeActions = {
                        AppBarActions(
                            listOf(
                                AppBar.Action(
                                    title = stringResource(MR.strings.action_select_all),
                                    icon = MaterialSymbols.Rounded.SelectAll,
                                    onClick = { onToggleAll(state.pages) },
                                ),
                                AppBar.Action(
                                    title = stringResource(MR.strings.action_select_inverse),
                                    icon = MaterialSymbols.Rounded.FlipToBack,
                                    onClick = onInvertSelection,
                                ),
                                AppBar.Action(
                                    title = stringResource(MR.strings.action_share),
                                    icon = MaterialSymbols.Rounded.Share,
                                    onClick = onShareSelected,
                                ),
                                AppBar.Action(
                                    title = stringResource(MR.strings.action_delete),
                                    icon = MaterialSymbols.Rounded.Delete,
                                    onClick = onDeleteSelected,
                                ),
                            ),
                        )
                    },
                    scrollBehavior = scrollBehavior,
                )
            } else {
                SearchToolbar(
                    searchQuery = state.query,
                    onChangeSearchQuery = onSearch,
                    titleContent = { AppBarTitle(stringResource(MR.strings.saved_pages)) },
                    navigateUp = navigateUp,
                    searchEnabled = !state.isEmpty,
                    actions = {
                        AppBarActions(
                            listOfNotNull(
                                AppBar.Action(
                                    title = stringResource(MR.strings.action_display_mode),
                                    icon = MaterialSymbols.Rounded.FilterList,
                                    onClick = onShowOptions,
                                ),
                                onFindOlder?.let {
                                    AppBar.OverflowAction(
                                        title = stringResource(MR.strings.saved_pages_find_older),
                                        onClick = it,
                                    )
                                },
                            ),
                        )
                    },
                    scrollBehavior = scrollBehavior,
                )
            }
        },
    ) { contentPadding ->
        when {
            state.isLoading -> LoadingScreen(Modifier.padding(contentPadding))
            state.isEmpty -> EmptyScreen(
                stringRes = MR.strings.saved_pages_empty,
                modifier = Modifier.padding(contentPadding),
                actions = onFindOlder?.let {
                    listOf(
                        EmptyScreenAction(
                            stringRes = MR.strings.saved_pages_find_older,
                            icon = MaterialSymbols.Rounded.Image,
                            onClick = it,
                        ),
                    )
                },
            )
            state.pages.isEmpty() -> EmptyScreen(
                stringRes = MR.strings.no_results_found,
                modifier = Modifier.padding(contentPadding),
                scene = CubeScene.LOST,
            )
            else -> FastScrollLazyVerticalGrid(
                columns = if (columns == 0) GridCells.Adaptive(112.dp) else GridCells.Fixed(columns),
                state = gridState,
                contentPadding = contentPadding + PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                topContentPadding = contentPadding.calculateTopPadding(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val hasHeaders = state.groups.size > 1 || state.groups.first().title != null
                state.groups.forEach { group ->
                    if (hasHeaders) {
                        item(
                            key = "group-${group.title}",
                            span = { GridItemSpan(maxLineSpan) },
                            contentType = "group",
                        ) {
                            GroupHeader(
                                group = group,
                                isSelecting = isSelecting,
                                onToggleAll = { onToggleAll(group.pages) },
                            )
                        }
                    }
                    items(items = group.pages, key = { it.uri }, contentType = { "page" }) { page ->
                        SavedPageItem(
                            page = page,
                            isSelected = page.uri in state.selection,
                            showWhole = showWholePages,
                            onClick = { if (isSelecting) onToggle(page) else onOpen(page) },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onToggle(page)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupHeader(group: SavedPageGroup, isSelecting: Boolean, onToggleAll: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = group.title ?: stringResource(MR.strings.saved_pages_other),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text(
            text = group.pages.size.toString(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        if (isSelecting) {
            IconButton(onClick = onToggleAll) {
                Icon(
                    imageVector = MaterialSymbols.Rounded.SelectAll,
                    contentDescription = stringResource(MR.strings.action_select_all),
                )
            }
        }
    }
}

@Composable
private fun SavedPageItem(
    page: SavedPage,
    isSelected: Boolean,
    showWhole: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val context = LocalContext.current
    val shape = MaterialTheme.shapes.small
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(PAGE_RATIO)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .semantics { selected = isSelected },
    ) {
        AsyncImage(
            model = remember(page.version) {
                ImageRequest.Builder(context)
                    .data(page.uri.toUri())
                    // An edited image keeps its uri, so that alone would show the old one
                    .memoryCacheKey("saved:${page.version}")
                    .crossfade(true)
                    .build()
            },
            contentDescription = page.title,
            contentScale = if (showWhole) ContentScale.Fit else ContentScale.Crop,
            alignment = if (showWhole) Alignment.Center else Alignment.TopCenter,
            modifier = Modifier.fillMaxSize(),
        )
        if (isSelected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                    .border(3.dp, MaterialTheme.colorScheme.primary, shape),
            )
            Icon(
                imageVector = MaterialSymbols.Rounded.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(24.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                    .padding(4.dp),
            )
        }
    }
}

@Composable
fun SavedPagesOptions(preferences: SavedPagesPreferences, onDismissRequest: () -> Unit) {
    val sort by preferences.sort.collectAsState()
    val columns by preferences.columns.collectAsState()
    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(vertical = 16.dp),
        ) {
            SettingsChipRow(MR.strings.action_sort) {
                listOf(
                    SavedPagesSort.NEWEST to MR.strings.saved_pages_sort_newest,
                    SavedPagesSort.OLDEST to MR.strings.saved_pages_sort_oldest,
                    SavedPagesSort.NAME to MR.strings.saved_pages_sort_name,
                ).forEach { (option, label) ->
                    FilterChip(
                        selected = sort == option,
                        onClick = { preferences.sort.set(option) },
                        label = { Text(stringResource(label)) },
                    )
                }
            }
            SliderItem(
                value = columns,
                valueRange = 0..8,
                label = stringResource(MR.strings.saved_pages_columns),
                valueString = if (columns == 0) stringResource(MR.strings.label_auto) else columns.toString(),
                onChange = preferences.columns::set,
            )
            CheckboxItem(stringResource(MR.strings.saved_pages_group), preferences.groupByManga)
            CheckboxItem(stringResource(MR.strings.saved_pages_whole), preferences.showWholePages)
        }
    }
}

@Composable
fun RenameSavedPageDialog(page: SavedPage, onDismissRequest: () -> Unit, onConfirm: (String) -> Unit) {
    var title by rememberSaveable { mutableStateOf(page.title) }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(MR.strings.saved_pages_rename)) },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) { Text(stringResource(MR.strings.action_cancel)) }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank() && title != page.title,
                onClick = {
                    onDismissRequest()
                    onConfirm(title)
                },
            ) {
                Text(stringResource(MR.strings.action_ok))
            }
        },
    )
}

private const val PAGE_RATIO = 2f / 3f
