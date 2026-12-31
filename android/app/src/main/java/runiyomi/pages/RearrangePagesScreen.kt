package runiyomi.pages

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.Link
import mihon.icons.materialsymbols.rounded.LinkOff
import runiyomi.local.DeleteLocalFilesDialog
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.util.plus

/** Lets the user put the pages of a local chapter in any order and join them, without touching the files. */
class RearrangePagesScreen(private val chapterUrl: String, private val chapterName: String) : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = assistedMetroViewModel<RearrangePagesViewModel, RearrangePagesViewModel.Factory> {
            create(chapterUrl)
        }
        val state by viewModel.state.collectAsState()
        // The names of the pages
        var selected by rememberSaveable { mutableStateOf(emptySet<String>()) }
        var isJoining by rememberSaveable { mutableStateOf(false) }
        var isDeleting by rememberSaveable { mutableStateOf(false) }
        val snackbarHostState = remember { SnackbarHostState() }
        val context = LocalContext.current
        LaunchedEffect(Unit) {
            for (failure in viewModel.deleteFailed) {
                snackbarHostState.showSnackbar(context.stringResource(MR.strings.local_delete_failed))
            }
        }
        BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }
        Scaffold(
            topBar = { scrollBehavior ->
                AppBar(
                    title = stringResource(MR.strings.rearrange_pages),
                    subtitle = chapterName,
                    navigateUp = navigator::pop,
                    scrollBehavior = scrollBehavior,
                    actions = {
                        if (state.canReset) {
                            AppBarActions(
                                listOf(
                                    AppBar.OverflowAction(
                                        title = stringResource(MR.strings.rearrange_pages_reset),
                                        onClick = viewModel::reset,
                                    ),
                                ),
                            )
                        }
                    },
                    actionModeCounter = selected.size,
                    onCancelActionMode = { selected = emptySet() },
                    actionModeActions = {
                        val pages = state.pages.orEmpty().filter { it.fileName in selected }
                        AppBarActions(
                            listOfNotNull(
                                AppBar.Action(
                                    title = stringResource(MR.strings.join_pages),
                                    icon = MaterialSymbols.Rounded.Link,
                                    onClick = { isJoining = true },
                                ).takeIf { pages.size > 1 && pages.all { it.canJoin } },
                                AppBar.Action(
                                    title = stringResource(MR.strings.join_pages_separate),
                                    icon = MaterialSymbols.Rounded.LinkOff,
                                    onClick = {
                                        viewModel.separate(selected)
                                        selected = emptySet()
                                    },
                                ).takeIf { pages.any { it.joined != null } },
                                AppBar.Action(
                                    title = stringResource(MR.strings.local_action_delete),
                                    icon = MaterialSymbols.Rounded.Delete,
                                    onClick = { isDeleting = true },
                                ).takeIf { state.canDelete && pages.size < state.pages.orEmpty().size },
                            ),
                        )
                    },
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { padding ->
            val pages = state.pages
            when {
                pages == null -> LoadingScreen(Modifier.padding(padding))
                pages.isEmpty() ->
                    EmptyScreen(MR.strings.rearrange_pages_unsupported, modifier = Modifier.padding(padding))
                else -> Pages(
                    pages = pages,
                    padding = padding,
                    selected = selected,
                    canDelete = state.canDelete,
                    onSelect = { name -> selected = if (name in selected) selected - name else selected + name },
                    getThumbnail = viewModel::getThumbnail,
                    onMove = viewModel::move,
                    onMoved = viewModel::save,
                )
            }
        }
        if (isDeleting) {
            val count = state.pages.orEmpty().filter { it.fileName in selected }.sumOf { it.fileNames.size }
            DeleteLocalFilesDialog(
                message = stringResource(MR.strings.rearrange_pages_delete, count),
                onDismissRequest = { isDeleting = false },
                onConfirm = {
                    viewModel.delete(selected)
                    selected = emptySet()
                },
            )
        }
        if (isJoining) {
            JoinPagesDialog(
                onDismissRequest = { isJoining = false },
                onJoin = {
                    viewModel.join(selected, it)
                    selected = emptySet()
                },
            )
        }
    }
}

@Composable
private fun Pages(
    pages: List<ReaderPage>,
    padding: PaddingValues,
    selected: Set<String>,
    canDelete: Boolean,
    onSelect: (String) -> Unit,
    getThumbnail: suspend (ReaderPage) -> Bitmap?,
    onMove: (from: Int, to: Int) -> Unit,
    onMoved: () -> Unit,
) {
    val gridState = rememberLazyGridState()
    // The hint above the pages is the first item
    val reorderableState = rememberReorderableLazyGridState(gridState, padding) { from, to ->
        onMove(from.index - 1, to.index - 1)
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(104.dp),
        modifier = Modifier.fillMaxSize(),
        state = gridState,
        contentPadding = padding + PaddingValues(MaterialTheme.padding.medium),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        item(key = "hint", span = { GridItemSpan(maxLineSpan) }) {
            Text(
                text = stringResource(MR.strings.rearrange_pages_hint) + "\n" + stringResource(
                    if (canDelete) MR.strings.rearrange_pages_select_hint else MR.strings.join_pages_hint,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        itemsIndexed(pages, key = { _, page -> page.key }) { index, page ->
            ReorderableItem(reorderableState, page.key) { isDragging ->
                val label = stringResource(MR.strings.rearrange_pages_position, index + 1)
                val joinedLabel = page.joined?.let { stringResource(MR.strings.join_pages_joined, it.pages.size) }
                val name = page.fileName.orEmpty()
                val isSelected = name in selected
                // Dragging isn't possible with a screen reader
                val earlier = CustomAccessibilityAction(stringResource(MR.strings.rearrange_pages_earlier)) {
                    onMove(index, index - 1)
                    onMoved()
                    true
                }
                val later = CustomAccessibilityAction(stringResource(MR.strings.rearrange_pages_later)) {
                    onMove(index, index + 1)
                    onMoved()
                    true
                }
                Surface(
                    selected = isSelected,
                    onClick = { onSelect(name) },
                    modifier = Modifier
                        .longPressDraggableHandle(onDragStopped = onMoved)
                        .semantics(mergeDescendants = true) {
                            contentDescription = listOfNotNull(label, joinedLabel).joinToString()
                            customActions = listOfNotNull(
                                earlier.takeIf { index > 0 },
                                later.takeIf { index < pages.lastIndex },
                            )
                        },
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = if (isSelected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else null,
                    shadowElevation = if (isDragging) 8.dp else 0.dp,
                ) {
                    Thumbnail(page, number = index + 1, getThumbnail)
                }
            }
        }
    }
}

@Composable
private fun Thumbnail(page: ReaderPage, number: Int, getThumbnail: suspend (ReaderPage) -> Bitmap?) {
    val bitmap by produceState<Bitmap?>(null, page.fileNames, page.joined?.layout) { value = getThumbnail(page) }
    Box(Modifier.fillMaxWidth().aspectRatio(2f / 3)) {
        bitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                // A joined page has another shape, which should be seen
                contentScale = if (page.joined != null) ContentScale.Fit else ContentScale.Crop,
            )
        }
        page.joined?.let {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(MaterialTheme.padding.extraSmall)
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(MaterialTheme.colorScheme.primary)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = MaterialSymbols.Rounded.Link,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onPrimary,
                )
                Text(
                    text = it.pages.size.toString(),
                    color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        Text(
            text = number.toString(),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(MaterialTheme.padding.extraSmall)
                .clip(MaterialTheme.shapes.extraSmall)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                .padding(horizontal = 6.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

// Names are unique within a chapter
private val ReaderPage.key get() = "page-$fileName"
