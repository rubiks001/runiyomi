package runiyomi.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.category.visualName
import eu.kanade.presentation.library.components.ContinueReadingButton
import eu.kanade.presentation.library.components.GlobalSearchItem
import eu.kanade.presentation.library.components.LibrarySection
import eu.kanade.presentation.library.components.ReportVisibleCategory
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.tachiyomi.ui.library.LibraryItem
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.KeyboardArrowDown
import mihon.icons.materialsymbols.rounded.KeyboardArrowUp
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.FastScrollLazyColumn
import tachiyomi.presentation.core.i18n.stringResource

/**
 * A shelf for every category, which can be moved sideways or opened to show all its books.
 *
 * @param columns how many books are next to each other, or 0 for as many as fit.
 */
@Composable
internal fun ShelfLibrary(
    sections: List<LibrarySection>,
    columns: Int,
    showTitles: Boolean,
    contentPadding: PaddingValues,
    selection: Set<Long>,
    onClick: (Category, LibraryManga) -> Unit,
    onLongClick: (Category, LibraryManga) -> Unit,
    onClickContinueReading: ((LibraryManga) -> Unit)?,
    searchQuery: String?,
    onGlobalSearchClicked: () -> Unit,
    keepReading: (@Composable () -> Unit)?,
    onCategoryVisible: (Category) -> Unit,
) {
    var openIds by rememberSaveable { mutableStateOf(longArrayOf()) }
    val isSearching = !searchQuery.isNullOrEmpty()
    val isSingle = sections.size == 1
    val isOpen = { section: LibrarySection -> isSearching || isSingle || section.category.id in openIds }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val perRow = if (columns > 0) columns else ((maxWidth - EdgePadding * 2) / 112.dp).toInt().coerceAtLeast(2)
        val bookWidth = (maxWidth - EdgePadding * 2) / perRow
        val state = rememberLazyListState()
        ReportVisibleCategory(
            sections = sections,
            leadingItems = listOf(isSearching, keepReading != null).count { it },
            firstVisibleItemIndex = { state.firstVisibleItemIndex },
            onCategoryVisible = onCategoryVisible,
            itemCount = { 1 + if (isOpen(it)) (it.items.size + perRow - 1) / perRow else 1 },
        )

        FastScrollLazyColumn(state = state, contentPadding = contentPadding) {
            if (isSearching) {
                item(contentType = "search") {
                    GlobalSearchItem(searchQuery = searchQuery, onClick = onGlobalSearchClicked)
                }
            }
            if (keepReading != null) {
                item(contentType = "keep_reading") {
                    Box(Modifier.padding(horizontal = EdgePadding - 4.dp)) { keepReading() }
                }
            }
            sections.forEach { section ->
                val open = isOpen(section)
                item(key = "header-${section.category.id}", contentType = "header") {
                    ShelfHeader(
                        section = section,
                        isOpen = open,
                        onClick = {
                            val id = section.category.id
                            openIds = if (id in openIds) openIds.filter { it != id }.toLongArray() else openIds + id
                        }.takeIf { !isSearching && !isSingle && section.items.size > perRow },
                    )
                }
                val book = @Composable { item: LibraryItem, width: Dp ->
                    Book(
                        item = item,
                        width = width,
                        showTitle = showTitles,
                        isSelected = item.id in selection,
                        onClick = { onClick(section.category, item.libraryManga) },
                        onLongClick = { onLongClick(section.category, item.libraryManga) },
                        onContinue = onClickContinueReading?.takeIf { item.unreadCount > 0 }
                            ?.let { { it(item.libraryManga) } },
                    )
                }
                if (open) {
                    items(items = section.items.chunked(perRow), contentType = { "row" }) { row ->
                        Row(Modifier.plank(bookWidth).padding(horizontal = EdgePadding)) {
                            row.forEach { book(it, bookWidth) }
                        }
                    }
                } else {
                    item(key = "shelf-${section.category.id}", contentType = "shelf") {
                        // A bit narrower, so the next one is seen to go on
                        val width = bookWidth * 0.92f
                        LazyRow(
                            modifier = Modifier.plank(width),
                            contentPadding = PaddingValues(horizontal = EdgePadding),
                        ) {
                            items(items = section.items, contentType = { "book" }) { book(it, width) }
                        }
                    }
                }
            }
        }
    }
}

private val EdgePadding = 12.dp
private val BookPadding = 5.dp
private val PlankHeight = 8.dp

private fun coverHeight(width: Dp) = (width - BookPadding * 2) / MangaCover.Book.ratio

/** The board the books stand on. */
@Composable
private fun Modifier.plank(bookWidth: Dp): Modifier {
    val color = MaterialTheme.colorScheme.secondaryContainer
    return fillMaxWidth().heightIn(min = coverHeight(bookWidth) + PlankHeight).drawBehind {
        val inset = 8.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(inset, coverHeight(bookWidth).toPx()),
            size = Size(size.width - inset * 2, PlankHeight.toPx()),
            cornerRadius = CornerRadius(3.dp.toPx()),
        )
    }
}

@Composable
private fun ShelfHeader(section: LibrarySection, isOpen: Boolean, onClick: (() -> Unit)?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        onClickLabel = stringResource(
                            if (isOpen) MR.strings.layout_show_as_shelf else MR.strings.layout_show_all,
                        ),
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = EdgePadding + BookPadding, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = section.category.visualName,
            modifier = Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            text = section.items.size.toString(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.titleMedium,
        )
        if (onClick != null) {
            Icon(
                imageVector = if (isOpen) {
                    MaterialSymbols.Rounded.KeyboardArrowUp
                } else {
                    MaterialSymbols.Rounded.KeyboardArrowDown
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Book(
    item: LibraryItem,
    width: Dp,
    showTitle: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onContinue: (() -> Unit)?,
) {
    Column(
        modifier = Modifier
            .width(width)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = BookPadding),
    ) {
        Box {
            val shape = MaterialTheme.shapes.extraSmall
            MangaCover.Book(
                data = item.coverData(),
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(3.dp, shape)
                    .background(MaterialTheme.colorScheme.surfaceVariant, shape)
                    .alpha(if (isSelected) SELECTED_COVER_ALPHA else 1f),
            )
            if (isSelected) {
                Box(Modifier.matchParentSize().border(4.dp, MaterialTheme.colorScheme.primary, shape))
            }
            OtherBadges(item, Modifier.align(Alignment.TopStart).padding(6.dp))
            UnreadCircle(item, Modifier.align(Alignment.TopEnd).padding(6.dp))
            if (onContinue != null) {
                ContinueReadingButton(
                    size = 32.dp,
                    iconSize = 20.dp,
                    onClick = onContinue,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
                )
            }
        }
        if (showTitle) {
            Text(
                text = item.libraryManga.manga.title,
                modifier = Modifier.padding(top = PlankHeight + 5.dp, bottom = 10.dp),
                style = MaterialTheme.typography.labelMedium,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Spacer(Modifier.height(PlankHeight + 14.dp))
        }
    }
}
