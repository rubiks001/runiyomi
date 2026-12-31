package runiyomi.local

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import coil3.compose.AsyncImage
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.components.DropdownMenu
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.delay
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Settings
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.LoadingScreen

/** Every folder that is read, as a card with its videos or chapters and how far they were watched. */
class FolderShelfScreen : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = metroViewModel<FolderShelfViewModel>()
        val state by viewModel.state.collectAsState()
        val progress by viewModel.progress.collectAsState()

        // Coming back from an episode changes how far a folder was watched
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { viewModel.refresh() } }

        Scaffold(
            topBar = { scrollBehavior ->
                Column {
                    AppBar(
                        title = stringResource(MR.strings.folder_shelf),
                        navigateUp = navigator::pop,
                        actions = {
                            AppBarActions(
                                persistentListOf(
                                    AppBar.Action(
                                        title = stringResource(MR.strings.local_folders),
                                        icon = MaterialSymbols.Rounded.Settings,
                                        onClick = { navigator.push(LocalFoldersScreen()) },
                                    ),
                                ),
                            )
                        },
                        scrollBehavior = scrollBehavior,
                    )
                    LocalReaderProgress(progress)
                }
            },
        ) { contentPadding ->
            val loaded = state
            when {
                loaded == null -> LoadingScreen()
                loaded.shelves.isEmpty() && loaded.hidden.isEmpty() -> EmptyScreen(MR.strings.folder_shelf_empty)
                else -> Shelves(loaded, contentPadding, viewModel, onOpen = { navigator.push(MangaScreen(it, true)) })
            }
        }
    }

    @Composable
    private fun Shelves(
        state: FolderShelfViewModel.State,
        contentPadding: PaddingValues,
        viewModel: FolderShelfViewModel,
        onOpen: (Long) -> Unit,
    ) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(156.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 16.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.shelves.forEach { shelf ->
                item(key = "shelf ${shelf.id}", span = { GridItemSpan(maxLineSpan) }) {
                    Title(
                        when {
                            shelf.isPhone -> stringResource(MR.strings.folder_shelf_phone)
                            else -> shelf.name ?: stringResource(MR.strings.local_folders_main)
                        },
                    )
                }
                items(shelf.folders, key = { it.url }) { folder ->
                    FolderCard(
                        folder = folder,
                        onOpen = { onOpen(folder.manga.id) },
                        onHide = { viewModel.hide(folder.url) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            if (state.hidden.isNotEmpty()) {
                item(key = "hidden", span = { GridItemSpan(maxLineSpan) }) {
                    Title(stringResource(MR.strings.folder_shelf_hidden))
                }
                items(state.hidden, key = { "hidden ${it.first}" }, span = { GridItemSpan(maxLineSpan) }) { (url, title) ->
                    ListItem(
                        headlineContent = { Text(title) },
                        trailingContent = {
                            TextButton(onClick = { viewModel.show(url) }) {
                                Text(stringResource(MR.strings.folder_shelf_show))
                            }
                        },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }

    @Composable
    private fun Title(text: String) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 12.dp).semantics { heading() },
        )
    }

    @Composable
    private fun FolderCard(folder: ShelfFolder, onOpen: () -> Unit, onHide: () -> Unit, modifier: Modifier = Modifier) {
        val haptic = LocalHapticFeedback.current
        var isMenuOpen by remember { mutableStateOf(false) }
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = modifier
                .clip(RoundedCornerShape(16.dp))
                .combinedClickable(
                    onClick = onOpen,
                    onLongClickLabel = stringResource(MR.strings.folder_shelf_hide),
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        isMenuOpen = true
                    },
                ),
        ) {
            Column {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    AsyncImage(
                        model = folder.manga,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 10f),
                    )
                }
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = folder.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        minLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when {
                            folder.isVideos -> stringResource(MR.strings.folder_shelf_watched, folder.seen, folder.total)
                            else -> stringResource(MR.strings.folder_shelf_read, folder.seen, folder.total)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LinearProgressIndicator(
                        progress = { if (folder.total == 0) 0f else folder.seen / folder.total.toFloat() },
                        modifier = Modifier.fillMaxWidth(),
                        drawStopIndicator = {},
                    )
                }
                Box {
                    DropdownMenu(expanded = isMenuOpen, onDismissRequest = { isMenuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(MR.strings.folder_shelf_hide)) },
                            onClick = {
                                isMenuOpen = false
                                onHide()
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Shows how far [LocalReader] is, and nothing while it has nothing to do. */
@Composable
fun LocalReaderProgress(progress: LocalReader.Progress?, modifier: Modifier = Modifier) {
    if (progress == null) return
    val part by animateFloatAsState(if (progress.total == 0) 0f else progress.done / progress.total.toFloat())
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            text = stringResource(MR.strings.local_reading, progress.done + 1, progress.total, progress.title),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        LinearProgressIndicator(progress = { part }, modifier = Modifier.fillMaxWidth(), drawStopIndicator = {})
    }
}

/** The same on any screen, thin enough not to be in the way. Only if it takes long enough to wonder about. */
@Composable
fun SlimReaderProgress(progress: LocalReader.Progress?, modifier: Modifier = Modifier) {
    var isLong by remember { mutableStateOf(false) }
    LaunchedEffect(progress == null) {
        isLong = false
        if (progress != null) {
            delay(600)
            isLong = true
        }
    }
    if (progress == null || !isLong) return
    val part by animateFloatAsState(if (progress.total == 0) 0f else progress.done / progress.total.toFloat())
    LinearProgressIndicator(
        progress = { part },
        modifier = modifier.fillMaxWidth().height(3.dp),
        drawStopIndicator = {},
    )
}
