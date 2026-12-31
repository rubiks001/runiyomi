package runiyomi.local

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.util.Screen
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.DragHandle
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.util.plus

/** Lets the user put the chapters of a local manga in any order, without touching the files. */
class RearrangeChaptersScreen(private val mangaId: Long) : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = assistedMetroViewModel<RearrangeChaptersViewModel, RearrangeChaptersViewModel.Factory> {
            create(mangaId)
        }
        val state by viewModel.state.collectAsState()
        Scaffold(
            topBar = { scrollBehavior ->
                AppBar(
                    title = stringResource(MR.strings.rearrange_chapters),
                    navigateUp = navigator::pop,
                    scrollBehavior = scrollBehavior,
                    actions = {
                        AppBarActions(
                            listOfNotNull(
                                AppBar.OverflowAction(
                                    title = stringResource(MR.strings.rearrange_chapters_by_name),
                                    onClick = viewModel::sortByName,
                                ),
                                AppBar.OverflowAction(
                                    title = stringResource(MR.strings.rearrange_chapters_by_date),
                                    onClick = viewModel::sortByDate,
                                ),
                                AppBar.OverflowAction(
                                    title = stringResource(MR.strings.rearrange_chapters_reverse),
                                    onClick = viewModel::reverse,
                                ),
                                AppBar.OverflowAction(
                                    title = stringResource(MR.strings.rearrange_pages_reset),
                                    onClick = viewModel::reset,
                                ).takeIf { state.isRearranged },
                            ),
                        )
                    },
                )
            },
        ) { padding ->
            when (val chapters = state.chapters) {
                null -> LoadingScreen(Modifier.padding(padding))
                else -> Chapters(chapters, padding, viewModel::move, viewModel::save)
            }
        }
    }
}

@Composable
private fun Chapters(
    chapters: List<Chapter>,
    padding: PaddingValues,
    onMove: (from: Int, to: Int) -> Unit,
    onMoved: () -> Unit,
) {
    val listState = rememberLazyListState()
    // The hint above the chapters is the first item
    val reorderableState = rememberReorderableLazyListState(listState, padding) { from, to ->
        onMove(from.index - 1, to.index - 1)
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = padding + PaddingValues(MaterialTheme.padding.medium),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        item(key = "hint") {
            Text(
                text = stringResource(MR.strings.rearrange_chapters_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        itemsIndexed(chapters, key = { _, chapter -> chapter.id }) { index, chapter ->
            ReorderableItem(reorderableState, chapter.id) { isDragging ->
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
                        .fillMaxWidth()
                        .longPressDraggableHandle(onDragStopped = onMoved)
                        .semantics(mergeDescendants = true) {
                            customActions = listOfNotNull(
                                earlier.takeIf { index > 0 },
                                later.takeIf { index < chapters.lastIndex },
                            )
                        },
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = if (isDragging) 8.dp else 0.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = chapter.name,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(
                            imageVector = MaterialSymbols.Rounded.DragHandle,
                            contentDescription = null,
                            // Moves right away, without holding it first
                            modifier = Modifier.draggableHandle(onDragStopped = onMoved),
                        )
                    }
                }
            }
        }
    }
}
