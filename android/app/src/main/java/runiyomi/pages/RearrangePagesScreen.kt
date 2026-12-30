package runiyomi.pages

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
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
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.util.plus

/** Lets the user put the pages of a local chapter in any order, without touching the files. */
class RearrangePagesScreen(private val chapterUrl: String, private val chapterName: String) : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = assistedMetroViewModel<RearrangePagesViewModel, RearrangePagesViewModel.Factory> {
            create(chapterUrl)
        }
        val state by viewModel.state.collectAsState()
        Scaffold(
            topBar = { scrollBehavior ->
                AppBar(
                    title = stringResource(MR.strings.rearrange_pages),
                    subtitle = chapterName,
                    navigateUp = navigator::pop,
                    scrollBehavior = scrollBehavior,
                    actions = {
                        if (state.isRearranged) {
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
                )
            },
        ) { padding ->
            val pages = state.pages
            when {
                pages == null -> LoadingScreen(Modifier.padding(padding))
                pages.isEmpty() ->
                    EmptyScreen(MR.strings.rearrange_pages_unsupported, modifier = Modifier.padding(padding))
                else -> Pages(
                    pages = pages,
                    padding = padding,
                    getThumbnail = viewModel::getThumbnail,
                    onMove = viewModel::move,
                    onMoved = viewModel::save,
                )
            }
        }
    }
}

@Composable
private fun Pages(
    pages: List<ReaderPage>,
    padding: PaddingValues,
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
                text = stringResource(MR.strings.rearrange_pages_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        itemsIndexed(pages, key = { _, page -> page.key }) { index, page ->
            ReorderableItem(reorderableState, page.key) { isDragging ->
                val label = stringResource(MR.strings.rearrange_pages_position, index + 1)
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
                    modifier = Modifier
                        .longPressDraggableHandle(onDragStopped = onMoved)
                        .semantics(mergeDescendants = true) {
                            contentDescription = label
                            customActions = listOfNotNull(
                                earlier.takeIf { index > 0 },
                                later.takeIf { index < pages.lastIndex },
                            )
                        },
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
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
    val bitmap by produceState<Bitmap?>(null, page.key) { value = getThumbnail(page) }
    Box(Modifier.fillMaxWidth().aspectRatio(2f / 3)) {
        bitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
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
