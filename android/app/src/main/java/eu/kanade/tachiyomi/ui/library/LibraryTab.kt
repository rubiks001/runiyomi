package eu.kanade.tachiyomi.ui.library

import androidx.activity.compose.BackHandler
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.animation.graphics.res.animatedVectorResource
import androidx.compose.animation.graphics.res.rememberAnimatedVectorPainter
import androidx.compose.animation.graphics.vector.AnimatedImageVector
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.util.fastAll
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cafe.adriel.voyager.navigator.tab.LocalTabNavigator
import cafe.adriel.voyager.navigator.tab.TabOptions
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.category.components.ChangeCategoryDialog
import eu.kanade.presentation.library.DeleteLibraryMangaDialog
import eu.kanade.presentation.library.LibrarySettingsDialog
import eu.kanade.presentation.library.components.LibraryContent
import eu.kanade.presentation.library.components.LibraryToolbar
import eu.kanade.presentation.manga.components.LibraryBottomActionMenu
import eu.kanade.presentation.util.Tab
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.library.LibraryUpdateWorker
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.GlobalSearchScreen
import eu.kanade.tachiyomi.ui.category.CategoryScreen
import eu.kanade.tachiyomi.ui.home.HomeScreen
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import eu.kanade.tachiyomi.util.system.workManager
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import mihon.app.di.appGraph
import mihon.feature.migration.config.MigrationConfigScreen
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.Help
import runiyomi.brand.CubeScene
import runiyomi.combine.CombineSheet
import runiyomi.layout.AppLayout
import runiyomi.layout.ContinueRow
import runiyomi.layout.KeepReadingPanel
import runiyomi.layout.LibraryNow
import runiyomi.layout.LocalAppLayout
import runiyomi.layout.LocalLibraryNow
import runiyomi.layout.QuickFilters
import runiyomi.layout.SpotlightTop
import runiyomi.layout.pickForSpotlight
import runiyomi.layout.readingIn
import runiyomi.moment.CubeMoments
import runiyomi.player.chapterIntent
import runiyomi.rubiks.questionsAddress
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.util.collectAsState
import tachiyomi.source.local.isLocal

data object LibraryTab : Tab {

    override val options: TabOptions
        @Composable
        get() {
            val isSelected = LocalTabNavigator.current.current.key == key
            val image = AnimatedImageVector.animatedVectorResource(R.drawable.animated_library)
            return TabOptions(
                index = 0u,
                title = stringResource(MR.strings.label_library),
                icon = rememberAnimatedVectorPainter(image, isSelected),
            )
        }

    override suspend fun onReselect(navigator: Navigator) {
        requestOpenSettingsSheet()
    }

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val haptic = LocalHapticFeedback.current

        val viewModel = metroViewModel<LibraryViewModel>()
        val settingsViewModel = metroViewModel<LibrarySettingsViewModel>()
        val state by viewModel.state.collectAsStateWithLifecycle()

        val snackbarHostState = remember { SnackbarHostState() }

        val onClickRefresh: suspend (Category?) -> Boolean = { category ->
            val started = LibraryUpdateWorker.startNow(context.workManager, category)
            scope.launch {
                val msgRes = when {
                    !started -> MR.strings.update_already_running
                    category != null -> MR.strings.updating_category
                    else -> MR.strings.updating_library
                }
                if (!started || !CubeMoments.show(context, CubeScene.CHECKING, msgRes)) {
                    snackbarHostState.showSnackbar(context.stringResource(msgRes))
                }
            }
            started
        }

        val layout = LocalAppLayout.current
        val displayMode by remember { viewModel.getDisplayMode() }
        val showAllCategories = state.showAllCategories ||
            (layout.showsAllCategories && (layout != AppLayout.SHELF || !displayMode.isList))

        val keepReadingMode by remember { context.appGraph.uiPreferences.keepReading }.collectAsState()
        val showKeepReading = keepReadingMode.resolve(inLayout = layout.showsKeepReading) && layout != AppLayout.DECK
        val reading by viewModel.reading.collectAsStateWithLifecycle()
        val opened = remember(showKeepReading, state.libraryData, state.displayedCategories) {
            if (!showKeepReading) return@remember emptyMap()
            state.displayedCategories.associate { it.id to readingIn(state.getItemsForCategory(it), LibraryItem::libraryManga) }
        }
        val lastRead = remember(opened) { opened.values.flatten().maxByOrNull { it.libraryManga.lastRead!! } }
        var isKeepReadingKnown by rememberSaveable { mutableStateOf(false) }
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        // An empty library looks the same before and after it's loaded, so that has to start it again too
        LaunchedEffect(showKeepReading, opened, state.isLoading) {
            if (!showKeepReading || state.isLoading) return@LaunchedEffect
            // Also after coming back from the reader
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                viewModel.findReading(listOfNotNull(lastRead?.id, opened[state.activeCategory?.id]?.firstOrNull()?.id).distinct())
                isKeepReadingKnown = true
                // These are further down or on another page
                viewModel.findReading(opened.values.flatten().map { it.id }.distinct())
            }
        }
        val showsNew by remember { context.appGraph.libraryPreferences.newShowUpdatesCount }.collectAsState()
        val newCount by remember { context.appGraph.libraryPreferences.newUpdatesCount }.collectAsState()
        val newChapters = if (showsNew) newCount else 0
        val picks = remember(layout, showKeepReading, state.libraryData, state.hasActiveFilters) {
            if (layout != AppLayout.SPOTLIGHT || !showKeepReading || state.hasActiveFilters) return@remember null
            pickForSpotlight(
                items = state.displayedCategories.flatMap { state.getItemsForCategory(it) },
                manga = LibraryItem::libraryManga,
            ).takeIf { it.onStage.isNotEmpty() }
        }
        // So the library doesn't jump down right after it appears
        val isLoading = state.isLoading || (showKeepReading && !isKeepReadingKnown)

        val onContinue: (LibraryManga) -> Unit = {
            scope.launch {
                val chapter = viewModel.getChapterToContinue(it.manga)
                if (chapter != null) {
                    context.startActivity(chapterIntent(context, chapter.mangaId, chapter.id, chapter.url))
                } else {
                    snackbarHostState.showSnackbar(context.stringResource(MR.strings.no_next_chapter))
                }
            }
        }

        val readingPanel: (LibraryItem) -> (@Composable () -> Unit)? = { item ->
            reading[item.id]?.let {
                {
                    KeepReadingPanel(
                        item = it,
                        enabled = !state.selectionMode,
                        onOpen = { navigator.push(MangaScreen(item.id)) },
                        onContinue = { onContinue(item.libraryManga) },
                    )
                }
            }
        }

        val toolbar: @Composable (TopAppBarScrollBehavior?) -> Unit = { scrollBehavior ->
            val title = state.getToolbarTitle(
                defaultTitle = stringResource(MR.strings.label_library),
                defaultCategoryTitle = stringResource(MR.strings.label_default),
                page = state.coercedActiveCategoryIndex,
            )
            LibraryToolbar(
                hasActiveFilters = state.hasActiveFilters,
                selectedCount = state.selection.size,
                title = title,
                onClickUnselectAll = viewModel::clearSelection,
                onClickSelectAll = viewModel::selectAll,
                onClickInvertSelection = viewModel::invertSelection,
                onClickFilter = viewModel::showSettingsDialog,
                onClickRefresh = { scope.launch { onClickRefresh(state.activeCategory) } },
                onClickGlobalUpdate = { scope.launch { onClickRefresh(null) } },
                onClickOpenRandomManga = {
                    scope.launch {
                        val randomItem = viewModel.getRandomLibraryItemForCurrentCategory()
                        if (randomItem != null) {
                            navigator.push(MangaScreen(randomItem.libraryManga.manga.id))
                        } else {
                            snackbarHostState.showSnackbar(
                                context.stringResource(MR.strings.information_no_entries_found),
                            )
                        }
                    }
                },
                searchQuery = state.searchQuery,
                onSearchQueryChange = viewModel::search,
                // For scroll overlay when no tab
                scrollBehavior = scrollBehavior.takeIf { !state.showCategoryTabs || layout.showsAllCategories },
            )
        }

        Scaffold(
            topBar = { scrollBehavior -> if (!layout.hasBarAtBottom) toolbar(scrollBehavior) },
            bottomBar = {
                Column {
                    if (layout.hasBarAtBottom) toolbar(null)
                    LibraryBottomActionMenu(
                        visible = state.selectionMode,
                        onChangeCategoryClicked = viewModel::openChangeCategoryDialog,
                        onMarkAsReadClicked = { viewModel.markReadSelection(true) },
                        onMarkAsUnreadClicked = { viewModel.markReadSelection(false) },
                        onDownloadClicked = viewModel::performDownloadAction
                            .takeIf { state.selectedManga.fastAll { !it.isLocal() } },
                        onDeleteClicked = viewModel::openDeleteMangaDialog,
                        onMigrateClicked = {
                            val selection = state.selection
                            viewModel.clearSelection()
                            navigator.push(MigrationConfigScreen(selection))
                        },
                        onCombineClicked = viewModel::openCombineDialog.takeIf { state.selection.size > 1 },
                    )
                }
            },
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        ) { contentPadding ->
            when {
                isLoading -> {
                    LoadingScreen(Modifier.padding(contentPadding))
                }
                state.searchQuery.isNullOrEmpty() && !state.hasActiveFilters && state.isLibraryEmpty -> {
                    val handler = LocalUriHandler.current
                    EmptyScreen(
                        stringRes = MR.strings.information_empty_library,
                        modifier = Modifier.padding(contentPadding),
                        actions = listOf(
                            EmptyScreenAction(
                                stringRes = MR.strings.getting_started_guide,
                                icon = MaterialSymbols.AutoMirroredRounded.Help,
                                onClick = { handler.openUri(questionsAddress(id = "manga")) },
                            ),
                        ),
                    )
                }
                else -> {
                    val isSearching = !state.searchQuery.isNullOrEmpty()
                    val now = remember(reading, showKeepReading, isSearching, newChapters) {
                        LibraryNow(
                            reading = reading,
                            showsReading = showKeepReading && !isSearching,
                            newChapters = newChapters,
                            onContinue = onContinue,
                            onShowNew = { scope.launch { HomeScreen.openTab(HomeScreen.Tab.Updates) } },
                        )
                    }
                    CompositionLocalProvider(LocalLibraryNow provides now) {
                        LibraryContent(
                            categories = state.displayedCategories,
                            searchQuery = state.searchQuery,
                            selection = state.selection,
                            contentPadding = contentPadding,
                            currentPage = state.coercedActiveCategoryIndex,
                            hasActiveFilters = state.hasActiveFilters,
                            showPageTabs = state.showCategoryTabs || !state.searchQuery.isNullOrEmpty(),
                            showAllCategories = showAllCategories,
                            onChangeCurrentPage = viewModel::updateActiveCategoryIndex,
                            onClickManga = { navigator.push(MangaScreen(it)) },
                            showContinueButton = state.showMangaContinueButton,
                            onContinueReadingClicked = onContinue,
                            quickFilters = {
                                QuickFilters(
                                    preferences = settingsViewModel.libraryPreferences,
                                    downloadedOnly = settingsViewModel.preferences.downloadedOnly.collectAsState().value,
                                )
                            },
                            keepReading = if (layout == AppLayout.SPOTLIGHT) {
                                picks?.takeIf { state.searchQuery.isNullOrEmpty() }?.let {
                                    {
                                        SpotlightTop(
                                            picks = it,
                                            reading = reading,
                                            selection = state.selection,
                                            onSelect = { manga ->
                                                val category = state.displayedCategories.find { it.id in manga.categories }
                                                    ?: state.displayedCategories.first()
                                                viewModel.toggleSelection(category, manga)
                                            },
                                            onOpen = { navigator.push(MangaScreen(it.manga.id)) },
                                            onContinue = onContinue,
                                        )
                                    }
                                }
                            } else {
                                lastRead?.takeIf { state.searchQuery.isNullOrEmpty() }?.let(readingPanel)
                            },
                            keepReadingIn = { category ->
                                val items = opened[category.id].orEmpty().takeIf { state.searchQuery.isNullOrEmpty() }.orEmpty()
                                when {
                                    items.isEmpty() -> null
                                    !showAllCategories -> readingPanel(items.first())
                                    // With a single category it would be the same as what is at the top
                                    state.hasActiveFilters || state.displayedCategories.size < 2 -> null
                                    else -> {
                                        {
                                            ContinueRow(
                                                items = items,
                                                reading = reading,
                                                enabled = !state.selectionMode,
                                                onOpen = { navigator.push(MangaScreen(it.manga.id)) },
                                                onContinue = onContinue,
                                            )
                                        }
                                    }
                                }
                            },
                            onToggleSelection = viewModel::toggleSelection,
                            onToggleRangeSelection = { category, manga ->
                                viewModel.toggleRangeSelection(category, manga)
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            onRefresh = { onClickRefresh(state.activeCategory) },
                            onRefreshAll = { onClickRefresh(null) },
                            onGlobalSearchClicked = {
                                navigator.push(GlobalSearchScreen(viewModel.state.value.searchQuery ?: ""))
                            },
                            getItemCountForCategory = { state.getItemCountForCategory(it) },
                            getDisplayMode = { viewModel.getDisplayMode() },
                            getColumnsForOrientation = { viewModel.getColumnsForOrientation(it) },
                            getItemsForCategory = { state.getItemsForCategory(it) },
                        )
                    }
                }
            }
        }

        val onDismissRequest = viewModel::closeDialog
        when (val dialog = state.dialog) {
            is LibraryViewModel.Dialog.SettingsSheet -> run {
                LibrarySettingsDialog(
                    onDismissRequest = onDismissRequest,
                    viewModel = settingsViewModel,
                    category = state.activeCategory,
                )
            }
            is LibraryViewModel.Dialog.ChangeCategory -> {
                ChangeCategoryDialog(
                    initialSelection = dialog.initialSelection,
                    onDismissRequest = onDismissRequest,
                    onEditCategories = {
                        viewModel.clearSelection()
                        navigator.push(CategoryScreen())
                    },
                    onConfirm = { include, exclude ->
                        viewModel.clearSelection()
                        viewModel.setMangaCategories(dialog.manga, include, exclude)
                    },
                )
            }
            is LibraryViewModel.Dialog.DeleteManga -> {
                DeleteLibraryMangaDialog(
                    containsLocalManga = dialog.manga.any(Manga::isLocal),
                    containsOnlineManga = dialog.manga.any { !it.isLocal() },
                    onDismissRequest = onDismissRequest,
                    onConfirm = { deleteManga, deleteChapter, deleteLocalFiles ->
                        viewModel.removeMangas(dialog.manga, deleteManga, deleteChapter, deleteLocalFiles)
                        viewModel.clearSelection()
                    },
                )
            }
            is LibraryViewModel.Dialog.Combine -> {
                CombineSheet(
                    members = dialog.members,
                    main = dialog.main,
                    onDismissRequest = onDismissRequest,
                    onConfirm = {
                        viewModel.combine(it)
                        viewModel.clearSelection()
                    },
                )
            }
            null -> {}
        }

        BackHandler(enabled = state.selectionMode || state.searchQuery != null) {
            when {
                state.selectionMode -> viewModel.clearSelection()
                state.searchQuery != null -> viewModel.search(null)
            }
        }

        // The keyboard would push the bar up below a search field at the bottom
        val isTyping = layout.hasBarAtBottom && WindowInsets.isImeVisible
        LaunchedEffect(state.selectionMode, state.dialog, isTyping) {
            HomeScreen.showBottomNav(!state.selectionMode && !isTyping)
        }

        LaunchedEffect(isLoading) {
            if (!isLoading) {
                (context as? MainActivity)?.ready = true
            }
        }
        // Lets startup be measured up to the library, not just its loading screen
        ReportDrawnWhen { !isLoading }

        LaunchedEffect(Unit) {
            launch { queryEvent.receiveAsFlow().collect(viewModel::search) }
            launch { requestSettingsSheetEvent.receiveAsFlow().collectLatest { viewModel.showSettingsDialog() } }
        }
    }

    // For invoking search from other screen
    private val queryEvent = Channel<String>()
    suspend fun search(query: String) = queryEvent.send(query)

    // For opening settings sheet in LibraryController
    private val requestSettingsSheetEvent = Channel<Unit>()
    private suspend fun requestOpenSettingsSheet() = requestSettingsSheetEvent.send(Unit)
}
