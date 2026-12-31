package runiyomi.trash

import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import coil3.compose.AsyncImage
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.util.Screen
import eu.kanade.presentation.util.relativeTimeSpanString
import eu.kanade.tachiyomi.util.system.toast
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.SelectAll
import mihon.icons.materialsymbols.rounded.Undo
import runiyomi.brand.CubeScene
import runiyomi.moment.CubeMoments
import runiyomi.trash.TrashedItem.Kind
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.ScrollbarLazyColumn
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.LoadingScreen

private val Kind.label
    get() = when (this) {
        Kind.MANGA -> MR.strings.trash_kind_manga
        Kind.CHAPTER -> MR.strings.trash_kind_chapters
        Kind.PAGE -> MR.strings.trash_kind_pages
        Kind.PICTURE -> MR.strings.trash_kind_pictures
    }

/** Everything the user deleted, to restore it or to delete it forever. */
class TrashScreen : Screen() {

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = metroViewModel<TrashViewModel>()
        val state by viewModel.state.collectAsState()

        var toDelete by remember { mutableStateOf<List<Trashed>>(emptyList()) }
        var isEmptying by remember { mutableStateOf(false) }

        LaunchedEffect(Unit) { viewModel.messages.collect { context.toast(it) } }
        BackHandler(enabled = state.selection.isNotEmpty(), onBack = viewModel::clearSelection)

        Scaffold(
            topBar = { scrollBehavior ->
                AppBar(
                    title = stringResource(MR.strings.trash),
                    navigateUp = navigator::pop,
                    actions = {
                        if (!state.items.isNullOrEmpty()) {
                            AppBarActions(
                                listOf(
                                    AppBar.OverflowAction(
                                        title = stringResource(MR.strings.trash_empty_now),
                                        onClick = { isEmptying = true },
                                    ),
                                ),
                            )
                        }
                    },
                    actionModeCounter = state.selection.size,
                    onCancelActionMode = viewModel::clearSelection,
                    actionModeActions = {
                        AppBarActions(
                            listOf(
                                AppBar.Action(
                                    title = stringResource(MR.strings.action_select_all),
                                    icon = MaterialSymbols.Rounded.SelectAll,
                                    onClick = viewModel::selectAll,
                                ),
                                AppBar.Action(
                                    title = stringResource(MR.strings.action_restore),
                                    icon = MaterialSymbols.Rounded.Undo,
                                    onClick = { viewModel.restore(state.selected) },
                                ),
                                AppBar.Action(
                                    title = stringResource(MR.strings.trash_delete_forever),
                                    icon = MaterialSymbols.Rounded.Delete,
                                    onClick = { toDelete = state.selected },
                                ),
                            ),
                        )
                    },
                    scrollBehavior = scrollBehavior,
                )
            },
        ) { contentPadding ->
            when {
                state.items == null -> LoadingScreen(Modifier.padding(contentPadding))
                state.items!!.isEmpty() ->
                    EmptyScreen(
                        stringRes = MR.strings.trash_nothing,
                        modifier = Modifier.padding(contentPadding),
                        scene = CubeScene.TRASH,
                    )
                else -> ScrollbarLazyColumn(contentPadding = contentPadding) {
                    if (state.isWorking) item(key = "working") { LinearProgressIndicator(Modifier.fillParentMaxWidth()) }
                    item(key = "info") {
                        Text(
                            text = if (viewModel.keepDays > 0) {
                                pluralStringResource(MR.plurals.trash_info, viewModel.keepDays, viewModel.keepDays)
                            } else {
                                stringResource(MR.strings.trash_info_forever)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(MaterialTheme.padding.medium),
                        )
                    }
                    item(key = "options") { Options(state, viewModel::sort, viewModel::show) }
                    items(state.shown, key = { it.key }) { trashed ->
                        TrashedRow(
                            trashed = trashed,
                            size = state.sizes[trashed.key],
                            isSelected = trashed.key in state.selection,
                            isSelecting = state.selection.isNotEmpty(),
                            getPreview = viewModel::getPreview,
                            onToggle = { viewModel.toggle(trashed) },
                            onRestore = { viewModel.restore(listOf(trashed)) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }

        if (toDelete.isNotEmpty()) {
            val items = toDelete
            ForeverDialog(
                title = stringResource(MR.strings.trash_delete_forever),
                text = stringResource(MR.strings.trash_delete_forever_warning),
                onDismissRequest = { toDelete = emptyList() },
                onConfirm = { viewModel.deleteForever(items) },
            )
        }
        if (isEmptying) {
            ForeverDialog(
                title = stringResource(MR.strings.trash_empty_now),
                text = stringResource(MR.strings.trash_empty_warning),
                onDismissRequest = { isEmptying = false },
                onConfirm = viewModel::empty,
            )
        }
    }
}

@Composable
private fun Options(state: TrashViewModel.State, onSort: (TrashViewModel.Sort) -> Unit, onShow: (Kind?) -> Unit) {
    var isSorting by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = MaterialTheme.padding.medium),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        Box {
            AssistChip(onClick = { isSorting = true }, label = { Text(stringResource(state.sort.label)) })
            DropdownMenu(expanded = isSorting, onDismissRequest = { isSorting = false }) {
                TrashViewModel.Sort.entries.forEach { sort ->
                    DropdownMenuItem(
                        text = { Text(stringResource(sort.label)) },
                        leadingIcon = { RadioButton(selected = sort == state.sort, onClick = null) },
                        onClick = {
                            onSort(sort)
                            isSorting = false
                        },
                    )
                }
            }
        }
        // With a single kind there's nothing to choose
        if (state.kinds.size > 1) {
            FilterChip(
                selected = state.kind == null,
                onClick = { onShow(null) },
                label = { Text(stringResource(MR.strings.all)) },
            )
            state.kinds.forEach { kind ->
                FilterChip(
                    selected = state.kind == kind,
                    onClick = { onShow(kind) },
                    label = { Text(stringResource(kind.label)) },
                )
            }
        }
    }
}

@Composable
private fun TrashedRow(
    trashed: Trashed,
    size: Long?,
    isSelected: Boolean,
    isSelecting: Boolean,
    getPreview: suspend (Trashed) -> Uri?,
    onToggle: () -> Unit,
    onRestore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val preview by produceState<Uri?>(null, trashed.key) { value = getPreview(trashed) }
    ListItem(
        modifier = modifier
            .semantics { selected = isSelected }
            .combinedClickable(onClick = onToggle, onLongClick = onToggle),
        colors = ListItemDefaults.colors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
        leadingContent = {
            Box(
                modifier = Modifier
                    .size(width = 44.dp, height = 60.dp)
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = MaterialSymbols.Rounded.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (preview != null) {
                    AsyncImage(
                        model = preview,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        },
        headlineContent = { Text(trashed.item.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                listOfNotNull(
                    trashed.item.mangaTitle.ifEmpty { null } ?: stringResource(trashed.item.kind.label),
                    trashed.item.fileType,
                    relativeTimeSpanString(trashed.deletedAt),
                    size?.let { Formatter.formatShortFileSize(context, it) },
                ).joinToString(" • "),
            )
        },
        trailingContent = {
            if (!isSelecting) {
                IconButton(onClick = onRestore) {
                    Icon(
                        imageVector = MaterialSymbols.Rounded.Undo,
                        contentDescription = stringResource(MR.strings.action_restore),
                    )
                }
            }
        },
    )
}

@Composable
private fun ForeverDialog(title: String, text: String, onDismissRequest: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        icon = CubeMoments.warningIcon(),
        title = { Text(title) },
        text = { Text(text) },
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
                Text(stringResource(MR.strings.trash_delete_forever), color = MaterialTheme.colorScheme.error)
            }
        },
    )
}
