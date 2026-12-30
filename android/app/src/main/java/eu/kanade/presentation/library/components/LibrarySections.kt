package eu.kanade.presentation.library.components

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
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
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.model.LibraryDisplayMode
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.MangaCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.FastScrollLazyVerticalGrid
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
internal fun List<LibrarySection>.sectionIndexAt(itemIndex: Int): Int {
    var end = 0
    forEachIndexed { index, section ->
        end += 1 + section.visibleItems.size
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
        onCategoryVisible = { category ->
            val index = categories.indexOfFirst { it.id == category.id }
            if (index != -1) onChangeCurrentPage(index)
        },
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
) {
    val showSearchItem = !searchQuery.isNullOrEmpty()

    if (displayMode == LibraryDisplayMode.StaggeredGrid) {
        val state = rememberLazyStaggeredGridState()
        if (showHeaders) {
            ReportVisibleCategory(sections, showSearchItem, { state.firstVisibleItemIndex }, onCategoryVisible)
        }
        LazyVerticalStaggeredGrid(
            state = state,
            columns = if (columns == 0) StaggeredGridCells.Adaptive(128.dp) else StaggeredGridCells.Fixed(columns),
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
            sections.forEach { section ->
                if (showHeaders) {
                    item(span = StaggeredGridItemSpan.FullLine, contentType = "library_header") {
                        LibrarySectionHeader(section, onClick = { onHeaderClick(section.category) })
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
        return
    }

    val state = rememberLazyGridState()
    if (showHeaders) {
        ReportVisibleCategory(sections, showSearchItem, { state.firstVisibleItemIndex }, onCategoryVisible)
    }
    FastScrollLazyVerticalGrid(
        state = state,
        columns = when {
            displayMode.isList -> GridCells.Fixed(1)
            columns == 0 -> GridCells.Adaptive(128.dp)
            else -> GridCells.Fixed(columns)
        },
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding + if (displayMode.isList) PaddingValues(vertical = 8.dp) else PaddingValues(8.dp),
        verticalArrangement = Arrangement.spacedBy(
            if (displayMode.isList) 0.dp else CommonMangaItemDefaults.GridVerticalSpacer,
        ),
        horizontalArrangement = Arrangement.spacedBy(CommonMangaItemDefaults.GridHorizontalSpacer),
    ) {
        globalSearchItem(searchQuery, onGlobalSearchClicked)
        sections.forEach { section ->
            if (showHeaders) {
                item(span = { GridItemSpan(maxLineSpan) }, contentType = "library_header") {
                    LibrarySectionHeader(section, onClick = { onHeaderClick(section.category) })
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

/** Keeps the active category, which "select all" and sorting act on, in step with scrolling. */
@Composable
private fun ReportVisibleCategory(
    sections: List<LibrarySection>,
    hasSearchItem: Boolean,
    firstVisibleItemIndex: () -> Int,
    onCategoryVisible: (Category) -> Unit,
) {
    val currentSections by rememberUpdatedState(sections)
    val currentHasSearchItem by rememberUpdatedState(hasSearchItem)
    val currentOnCategoryVisible by rememberUpdatedState(onCategoryVisible)
    LaunchedEffect(Unit) {
        snapshotFlow {
            val index = firstVisibleItemIndex() - (if (currentHasSearchItem) 1 else 0)
            currentSections.getOrNull(currentSections.sectionIndexAt(index))?.category
        }
            .distinctUntilChanged()
            .collect { if (it != null) currentOnCategoryVisible(it) }
    }
}

@Composable
private fun LibrarySectionHeader(
    section: LibrarySection,
    onClick: () -> Unit,
) {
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
    val coverData = MangaCover(
        mangaId = manga.id,
        sourceId = manga.source,
        isMangaFavorite = manga.favorite,
        url = manga.thumbnailUrl,
        lastModified = manga.coverLastModified,
    )
    val onContinue: (() -> Unit)? = if (onClickContinueReading != null && item.unreadCount > 0) {
        { onClickContinueReading(item.libraryManga) }
    } else {
        null
    }

    when (displayMode) {
        LibraryDisplayMode.List -> MangaListItem(
            isSelected = isSelected,
            title = manga.title,
            coverData = coverData,
            badge = {
                DownloadsBadge(count = item.badges.downloadCount)
                UnreadBadge(count = item.badges.unreadCount)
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
                LanguageBadge(isLocal = item.badges.isLocal, sourceLanguage = item.badges.sourceLanguage)
            },
            onClick = onClick,
            onLongClick = onLongClick,
            onClickContinueReading = onContinue,
        )
    }
}
