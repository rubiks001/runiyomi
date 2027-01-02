package eu.kanade.presentation.library.components

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import eu.kanade.core.preference.PreferenceMutableState
import eu.kanade.presentation.category.visualName
import eu.kanade.tachiyomi.ui.library.LibraryItem
import kotlinx.coroutines.flow.distinctUntilChanged
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.KeyboardArrowDown
import mihon.icons.materialsymbols.rounded.KeyboardArrowUp
import runiyomi.layout.AlphabetBar
import runiyomi.layout.AlphabetBarRoom
import runiyomi.layout.AppLayout
import runiyomi.layout.BookcaseLibrary
import runiyomi.layout.DeckLibrary
import runiyomi.layout.IndexCell
import runiyomi.layout.LocalAppLayout
import runiyomi.layout.MagazineLibrary
import runiyomi.layout.MosaicLibrary
import runiyomi.layout.PanelCell
import runiyomi.layout.PosterCell
import runiyomi.layout.ShelfLibrary
import runiyomi.layout.SpotlightCell
import runiyomi.layout.coverData
import runiyomi.layout.findLetters
import runiyomi.layout.showsLetters
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.model.LibraryDisplayMode
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.FastScrollLazyVerticalGrid
import tachiyomi.presentation.core.components.StaggeredGridFastScroller
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.plus

internal data class LibrarySection(
    val category: Category,
    val items: List<LibraryItem>,
    val collapsed: Boolean = false,
) {
    val visibleItems: List<LibraryItem>
        get() = if (collapsed) emptyList() else items
}

/** Index of the section holding the item at [itemIndex], given one header per section. */
internal fun List<LibrarySection>.sectionIndexAt(
    itemIndex: Int,
    itemCount: (LibrarySection) -> Int = { 1 + it.visibleItems.size },
): Int {
    var end = 0
    forEachIndexed { index, section ->
        end += itemCount(section)
        if (itemIndex < end) return index
    }
    return lastIndex.coerceAtLeast(0)
}

/**
 * Every category on one page, one after the other.
 */
@Composable
internal fun LibraryAllCategories(
    categories: List<Category>,
    contentPadding: PaddingValues,
    hasActiveFilters: Boolean,
    selection: Set<Long>,
    searchQuery: String?,
    onGlobalSearchClicked: () -> Unit,
    onChangeCurrentPage: (Int) -> Unit,
    getDisplayMode: (Int) -> PreferenceMutableState<LibraryDisplayMode>,
    getColumnsForOrientation: (Boolean) -> PreferenceMutableState<Int>,
    getItemsForCategory: (Category) -> List<LibraryItem>,
    onClickManga: (Category, LibraryManga) -> Unit,
    onLongClickManga: (Category, LibraryManga) -> Unit,
    onClickContinueReading: ((LibraryManga) -> Unit)?,
    onContinueReading: (LibraryManga) -> Unit,
    keepReading: (@Composable () -> Unit)?,
    keepReadingIn: (Category) -> (@Composable () -> Unit)?,
) {
    var collapsedIds by rememberSaveable { mutableStateOf(longArrayOf()) }
    val isSearching = !searchQuery.isNullOrEmpty()
    val sections = categories
        .map { LibrarySection(it, getItemsForCategory(it), collapsed = !isSearching && it.id in collapsedIds) }
        // Categories without a match would only push the results further down
        .let { all -> if (isSearching || hasActiveFilters) all.filter { it.items.isNotEmpty() } else all }

    if (sections.all { it.items.isEmpty() }) {
        LibraryPagerEmptyScreen(
            searchQuery = searchQuery,
            hasActiveFilters = hasActiveFilters,
            contentPadding = contentPadding,
            onGlobalSearchClicked = onGlobalSearchClicked,
        )
        return
    }

    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val displayMode by remember { getDisplayMode(0) }
    val columns by remember(isLandscape) { getColumnsForOrientation(isLandscape) }

    val onCategoryVisible: (Category) -> Unit = { category ->
        val index = categories.indexOfFirst { it.id == category.id }
        if (index != -1) onChangeCurrentPage(index)
    }

    val layout = LocalAppLayout.current
    if (layout == AppLayout.SHELF && !displayMode.isList) {
        ShelfLibrary(
            sections = sections,
            columns = columns,
            showTitles = displayMode != LibraryDisplayMode.CoverOnlyGrid,
            contentPadding = contentPadding,
            selection = selection,
            onClick = onClickManga,
            onLongClick = onLongClickManga,
            onClickContinueReading = onClickContinueReading,
            searchQuery = searchQuery,
            onGlobalSearchClicked = onGlobalSearchClicked,
            keepReading = keepReading,
            keepReadingIn = keepReadingIn,
            onCategoryVisible = onCategoryVisible,
        )
        return
    }
    if (layout == AppLayout.BOOKCASE) {
        BookcaseLibrary(
            sections = sections,
            contentPadding = contentPadding,
            selection = selection,
            onClick = onClickManga,
            onLongClick = onLongClickManga,
            onClickContinueReading = onClickContinueReading,
            searchQuery = searchQuery,
            onGlobalSearchClicked = onGlobalSearchClicked,
            keepReading = keepReading,
            onCategoryVisible = onCategoryVisible,
        )
        return
    }
    if (layout == AppLayout.DECK && !isSearching) {
        DeckLibrary(
            sections = sections,
            contentPadding = contentPadding,
            selection = selection,
            onClick = onClickManga,
            onLongClick = onLongClickManga,
            onContinue = onContinueReading,
            onCategoryVisible = onCategoryVisible,
        )
        return
    }

    LibrarySections(
        sections = sections,
        showHeaders = true,
        displayMode = displayMode,
        columns = columns,
        contentPadding = contentPadding,
        selection = selection,
        onClick = onClickManga,
        onLongClick = onLongClickManga,
        onClickContinueReading = onClickContinueReading,
        searchQuery = searchQuery,
        onGlobalSearchClicked = onGlobalSearchClicked,
        onHeaderClick = { category ->
            collapsedIds = if (category.id in collapsedIds) {
                collapsedIds.filter { it != category.id }.toLongArray()
            } else {
                collapsedIds + category.id
            }
        },
        onCategoryVisible = onCategoryVisible,
        keepReading = keepReading,
        keepReadingIn = keepReadingIn,
    )
}

@Composable
internal fun LibrarySections(
    sections: List<LibrarySection>,
    showHeaders: Boolean,
    displayMode: LibraryDisplayMode,
    columns: Int,
    contentPadding: PaddingValues,
    selection: Set<Long>,
    onClick: (Category, LibraryManga) -> Unit,
    onLongClick: (Category, LibraryManga) -> Unit,
    onClickContinueReading: ((LibraryManga) -> Unit)?,
    searchQuery: String?,
    onGlobalSearchClicked: () -> Unit,
    onHeaderClick: (Category) -> Unit = {},
    onCategoryVisible: (Category) -> Unit = {},
    keepReading: (@Composable () -> Unit)? = null,
    keepReadingIn: (Category) -> (@Composable () -> Unit)? = { null },
) {
    val layout = LocalAppLayout.current
    if (layout == AppLayout.MOSAIC) {
        MosaicLibrary(
            sections = sections,
            showHeaders = showHeaders,
            contentPadding = contentPadding,
            selection = selection,
            onClick = onClick,
            onLongClick = onLongClick,
            onClickContinueReading = onClickContinueReading,
            searchQuery = searchQuery,
            onGlobalSearchClicked = onGlobalSearchClicked,
            onHeaderClick = onHeaderClick,
            onCategoryVisible = onCategoryVisible,
        )
        return
    }
    if (layout == AppLayout.MAGAZINE) {
        MagazineLibrary(
            sections = sections,
            showHeaders = showHeaders,
            contentPadding = contentPadding,
            selection = selection,
            onClick = onClick,
            onLongClick = onLongClick,
            onClickContinueReading = onClickContinueReading,
            searchQuery = searchQuery,
            onGlobalSearchClicked = onGlobalSearchClicked,
            onHeaderClick = onHeaderClick,
            onCategoryVisible = onCategoryVisible,
        )
        return
    }
    val showSearchItem = !searchQuery.isNullOrEmpty()
    val leadingItems = listOf(showSearchItem, keepReading != null).count { it }
    val isList = displayMode.isList || layout == AppLayout.INDEX
    // The room for the letters comes off the covers, so every category has the same number next to each other
    val coverWidth = { hasAlphabet: Boolean ->
        val width = when (layout) {
            AppLayout.PANELS -> 108.dp
            AppLayout.POSTER -> 160.dp
            else -> 128.dp
        }
        if (hasAlphabet) width - 8.dp else width
    }

    val showAlphabet = showsLetters()

    if (!isList && (displayMode == LibraryDisplayMode.StaggeredGrid || layout == AppLayout.POSTER)) {
        val state = rememberLazyStaggeredGridState()
        if (showHeaders) {
            ReportVisibleCategory(sections, leadingItems, { state.firstVisibleItemIndex }, onCategoryVisible)
        }
        WithAlphabet(
            sections = sections,
            enabled = showAlphabet,
            leadingItems = leadingItems,
            showHeaders = showHeaders,
            contentPadding = contentPadding,
            firstVisibleItemIndex = { state.firstVisibleItemIndex },
            isScrolling = { state.isScrollInProgress },
            onScrollTo = { state.requestScrollToItem(it) },
        ) { contentPadding, hasAlphabet ->
            StaggeredGridFastScroller(
                state = state,
                thumbAllowed = { !hasAlphabet },
                topContentPadding = contentPadding.calculateTopPadding(),
                bottomContentPadding = contentPadding.calculateBottomPadding(),
            ) {
                LazyVerticalStaggeredGrid(
                    state = state,
                    columns = if (columns == 0) StaggeredGridCells.Adaptive(coverWidth(hasAlphabet)) else StaggeredGridCells.Fixed(columns),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = contentPadding + PaddingValues(8.dp),
                    verticalItemSpacing = CommonMangaItemDefaults.GridVerticalSpacer,
                    horizontalArrangement = Arrangement.spacedBy(CommonMangaItemDefaults.GridHorizontalSpacer),
                ) {
                    if (showSearchItem) {
                        item(span = StaggeredGridItemSpan.FullLine) {
                            GlobalSearchItem(searchQuery = searchQuery.orEmpty(), onClick = onGlobalSearchClicked)
                        }
                    }
                    if (keepReading != null) {
                        item(span = StaggeredGridItemSpan.FullLine, contentType = "keep_reading") { keepReading() }
                    }
                    sections.forEach { section ->
                        if (showHeaders) {
                            item(span = StaggeredGridItemSpan.FullLine, contentType = "library_header") {
                                LibrarySectionHeader(section, keepReadingIn(section.category), onClick = { onHeaderClick(section.category) })
                            }
                        }
                        items(items = section.visibleItems, contentType = { displayMode }) { item ->
                            LibraryCell(
                                displayMode = displayMode,
                                item = item,
                                isSelected = item.id in selection,
                                onClick = { onClick(section.category, item.libraryManga) },
                                onLongClick = { onLongClick(section.category, item.libraryManga) },
                                onClickContinueReading = onClickContinueReading,
                            )
                        }
                    }
                }
            }
        }
        return
    }

    val state = rememberLazyGridState()
    if (showHeaders) {
        ReportVisibleCategory(sections, leadingItems, { state.firstVisibleItemIndex }, onCategoryVisible)
    }
    WithAlphabet(
        sections = sections,
        enabled = showAlphabet,
        leadingItems = leadingItems,
        showHeaders = showHeaders,
        contentPadding = contentPadding,
        firstVisibleItemIndex = { state.firstVisibleItemIndex },
        isScrolling = { state.isScrollInProgress },
        onScrollTo = { state.requestScrollToItem(it) },
    ) { contentPadding, hasAlphabet ->
        FastScrollLazyVerticalGrid(
            state = state,
            thumbAllowed = { !hasAlphabet },
            topContentPadding = contentPadding.calculateTopPadding(),
            columns = when {
                layout == AppLayout.INDEX -> GridCells.Adaptive(360.dp)
                isList -> GridCells.Fixed(1)
                columns == 0 -> GridCells.Adaptive(coverWidth(hasAlphabet))
                else -> GridCells.Fixed(columns)
            },
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding + if (isList) PaddingValues(vertical = 8.dp) else PaddingValues(8.dp),
            verticalArrangement = Arrangement.spacedBy(
                if (isList) 0.dp else CommonMangaItemDefaults.GridVerticalSpacer,
            ),
            horizontalArrangement = Arrangement.spacedBy(CommonMangaItemDefaults.GridHorizontalSpacer),
        ) {
            globalSearchItem(searchQuery, onGlobalSearchClicked)
            if (keepReading != null) {
                item(span = { GridItemSpan(maxLineSpan) }, contentType = "keep_reading") {
                    Box(Modifier.padding(horizontal = if (isList) 12.dp else 0.dp)) { keepReading() }
                }
            }
            sections.forEach { section ->
                if (showHeaders) {
                    item(span = { GridItemSpan(maxLineSpan) }, contentType = "library_header") {
                        LibrarySectionHeader(section, keepReadingIn(section.category), onClick = { onHeaderClick(section.category) })
                    }
                }
                items(items = section.visibleItems, contentType = { displayMode }) { item ->
                    LibraryCell(
                        displayMode = displayMode,
                        item = item,
                        isSelected = item.id in selection,
                        onClick = { onClick(section.category, item.libraryManga) },
                        onLongClick = { onLongClick(section.category, item.libraryManga) },
                        onClickContinueReading = onClickContinueReading,
                    )
                }
            }
        }
    }
}

/** Puts letters next to the category that is on the screen, if it is sorted by title. */
@Composable
private fun WithAlphabet(
    sections: List<LibrarySection>,
    enabled: Boolean,
    leadingItems: Int,
    showHeaders: Boolean,
    contentPadding: PaddingValues,
    firstVisibleItemIndex: () -> Int,
    isScrolling: () -> Boolean,
    onScrollTo: (Int) -> Unit,
    content: @Composable (contentPadding: PaddingValues, hasAlphabet: Boolean) -> Unit,
) {
    val headerSize = if (showHeaders) 1 else 0
    val current by remember(sections, leadingItems, headerSize) {
        derivedStateOf {
            sections.sectionIndexAt(firstVisibleItemIndex() - leadingItems) { headerSize + it.visibleItems.size }
        }
    }
    val marks = remember(sections, enabled) {
        sections.map { section ->
            if (enabled) findLetters(section.visibleItems.map { it.libraryManga.manga.title }) else emptyList()
        }
    }
    val hasAlphabet = marks.any { it.isNotEmpty() }
    Box {
        content(if (hasAlphabet) contentPadding + PaddingValues(end = AlphabetBarRoom) else contentPadding, hasAlphabet)
        val letters = marks.getOrNull(current).orEmpty()
        if (letters.isEmpty()) return@Box
        // The first title of this category
        val start = leadingItems + headerSize +
            sections.take(current).sumOf { headerSize + it.visibleItems.size }
        AlphabetBar(
            marks = letters,
            currentIndex = { firstVisibleItemIndex() - start },
            isScrolling = isScrolling,
            onLetter = { onScrollTo(start + it.index) },
            modifier = Modifier.align(Alignment.CenterEnd).padding(contentPadding).padding(vertical = 12.dp),
        )
    }
}

/** Keeps the active category, which "select all" and sorting act on, in step with scrolling. */
@Composable
internal fun ReportVisibleCategory(
    sections: List<LibrarySection>,
    leadingItems: Int,
    firstVisibleItemIndex: () -> Int,
    onCategoryVisible: (Category) -> Unit,
    itemCount: (LibrarySection) -> Int = { 1 + it.visibleItems.size },
) {
    val currentSections by rememberUpdatedState(sections)
    val currentLeadingItems by rememberUpdatedState(leadingItems)
    val currentItemCount by rememberUpdatedState(itemCount)
    val currentOnCategoryVisible by rememberUpdatedState(onCategoryVisible)
    LaunchedEffect(Unit) {
        snapshotFlow {
            val index = firstVisibleItemIndex() - currentLeadingItems
            currentSections.getOrNull(currentSections.sectionIndexAt(index, currentItemCount))?.category
        }
            .distinctUntilChanged()
            .collect { if (it != null) currentOnCategoryVisible(it) }
    }
}

@Composable
internal fun LibrarySectionHeader(
    section: LibrarySection,
    keepReading: (@Composable () -> Unit)?,
    onClick: () -> Unit,
) = Column {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = section.category.visualName,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text(
            text = section.items.size.toString(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Icon(
            imageVector = if (section.collapsed) {
                MaterialSymbols.Rounded.KeyboardArrowDown
            } else {
                MaterialSymbols.Rounded.KeyboardArrowUp
            },
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    // Part of the header, as the letters count one of them for each category
    if (!section.collapsed) keepReading?.invoke()
}

@Composable
private fun LibraryCell(
    displayMode: LibraryDisplayMode,
    item: LibraryItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onClickContinueReading: ((LibraryManga) -> Unit)?,
) {
    val manga = item.libraryManga.manga
    val coverData = item.coverData()
    val onContinue: (() -> Unit)? = if (onClickContinueReading != null && item.unreadCount > 0) {
        { onClickContinueReading(item.libraryManga) }
    } else {
        null
    }

    when (LocalAppLayout.current) {
        AppLayout.INDEX -> return IndexCell(item, coverData, isSelected, onClick, onLongClick, onContinue)
        AppLayout.PANELS -> if (!displayMode.isList) {
            return PanelCell(
                item = item,
                coverData = coverData,
                showTitle = displayMode != LibraryDisplayMode.CoverOnlyGrid,
                ownRatio = displayMode == LibraryDisplayMode.StaggeredGrid,
                isSelected = isSelected,
                onClick = onClick,
                onLongClick = onLongClick,
                onContinue = onContinue,
            )
        }
        // With a flexible grid, covers have their own shape and the title on them
        AppLayout.SPOTLIGHT -> if (!displayMode.isList && displayMode != LibraryDisplayMode.StaggeredGrid) {
            return SpotlightCell(
                item = item,
                showTitle = displayMode != LibraryDisplayMode.CoverOnlyGrid,
                isSelected = isSelected,
                onClick = onClick,
                onLongClick = onLongClick,
                onContinue = onContinue,
            )
        }
        AppLayout.POSTER -> if (!displayMode.isList) {
            return PosterCell(
                item = item,
                coverData = coverData,
                showTitle = displayMode != LibraryDisplayMode.CoverOnlyGrid,
                isSelected = isSelected,
                onClick = onClick,
                onLongClick = onLongClick,
                onContinue = onContinue,
            )
        }
        else -> {}
    }

    when (displayMode) {
        LibraryDisplayMode.List -> MangaListItem(
            isSelected = isSelected,
            title = manga.title,
            coverData = coverData,
            badge = {
                DownloadsBadge(count = item.badges.downloadCount)
                UnreadBadge(count = item.badges.unreadCount)
                CombinedBadge(isCombined = item.badges.isCombined)
                LanguageBadge(isLocal = item.badges.isLocal, sourceLanguage = item.badges.sourceLanguage)
            },
            onClick = onClick,
            onLongClick = onLongClick,
            onClickContinueReading = onContinue,
        )
        LibraryDisplayMode.DetailedList -> MangaDetailedListItem(
            isSelected = isSelected,
            title = manga.title,
            author = manga.author,
            progress = stringResource(
                MR.strings.library_read_progress,
                item.libraryManga.readCount,
                item.libraryManga.totalChapters,
            ),
            coverData = coverData,
            badge = {
                DownloadsBadge(count = item.badges.downloadCount)
                UnreadBadge(count = item.badges.unreadCount)
                CombinedBadge(isCombined = item.badges.isCombined)
                LanguageBadge(isLocal = item.badges.isLocal, sourceLanguage = item.badges.sourceLanguage)
            },
            onClick = onClick,
            onLongClick = onLongClick,
            onClickContinueReading = onContinue,
        )
        LibraryDisplayMode.CompactGrid, LibraryDisplayMode.CoverOnlyGrid -> MangaCompactGridItem(
            isSelected = isSelected,
            title = manga.title.takeIf { displayMode == LibraryDisplayMode.CompactGrid },
            coverData = coverData,
            coverBadgeStart = {
                DownloadsBadge(count = item.badges.downloadCount)
                UnreadBadge(count = item.badges.unreadCount)
            },
            coverBadgeEnd = {
                CombinedBadge(isCombined = item.badges.isCombined)
                LanguageBadge(isLocal = item.badges.isLocal, sourceLanguage = item.badges.sourceLanguage)
            },
            onClick = onClick,
            onLongClick = onLongClick,
            onClickContinueReading = onContinue,
        )
        LibraryDisplayMode.ComfortableGrid -> MangaComfortableGridItem(
            isSelected = isSelected,
            title = manga.title,
            coverData = coverData,
            coverBadgeStart = {
                DownloadsBadge(count = item.badges.downloadCount)
                UnreadBadge(count = item.badges.unreadCount)
            },
            coverBadgeEnd = {
                CombinedBadge(isCombined = item.badges.isCombined)
                LanguageBadge(isLocal = item.badges.isLocal, sourceLanguage = item.badges.sourceLanguage)
            },
            onClick = onClick,
            onLongClick = onLongClick,
            onClickContinueReading = onContinue,
        )
        LibraryDisplayMode.StaggeredGrid -> MangaStaggeredGridItem(
            isSelected = isSelected,
            title = manga.title,
            coverData = coverData,
            coverBadgeStart = {
                DownloadsBadge(count = item.badges.downloadCount)
                UnreadBadge(count = item.badges.unreadCount)
            },
            coverBadgeEnd = {
                CombinedBadge(isCombined = item.badges.isCombined)
                LanguageBadge(isLocal = item.badges.isLocal, sourceLanguage = item.badges.sourceLanguage)
            },
            onClick = onClick,
            onLongClick = onLongClick,
            onClickContinueReading = onContinue,
        )
    }
}
