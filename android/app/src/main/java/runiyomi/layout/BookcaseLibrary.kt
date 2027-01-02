package runiyomi.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import eu.kanade.presentation.category.visualName
import eu.kanade.presentation.library.components.CombinedBadge
import eu.kanade.presentation.library.components.DownloadsBadge
import eu.kanade.presentation.library.components.GlobalSearchItem
import eu.kanade.presentation.library.components.LanguageBadge
import eu.kanade.presentation.library.components.LibrarySection
import eu.kanade.presentation.library.components.ReportVisibleCategory
import eu.kanade.presentation.library.components.sectionIndexAt
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.tachiyomi.ui.library.LibraryItem
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.KeyboardArrowDown
import mihon.icons.materialsymbols.rounded.KeyboardArrowUp
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.FastScrollLazyColumn
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.plus

private const val BOARD_ROOM = 176
private val EdgePadding = 16.dp
private val BookGap = 3.dp
private val BoardHeight = 9.dp
private val BookShape = RoundedCornerShape(3.dp)

/** Books side by side with their backs to the reader, as in a real bookcase. What is being read shows its cover. */
@Composable
internal fun BookcaseLibrary(
    sections: List<LibrarySection>,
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
    val now = LocalLibraryNow.current

    val showLetters = showsLetters()
    val letters = remember(sections, showLetters) {
        sections.map { section ->
            if (showLetters) findLetters(section.items.map { it.libraryManga.manga.title }) else emptyList()
        }
    }
    val hasLetters = letters.any { it.isNotEmpty() }
    val shelves = remember(sections) { sections.map { Shelf(it.items) } }
    // Of the boards that can be moved sideways and are on the screen
    val rows = remember { mutableStateMapOf<Long, LazyListState>() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val room = maxWidth - EdgePadding * 2 - if (hasLetters) AlphabetBarRoom else 0.dp
        val boards = remember(shelves, room) { shelves.map { it.boards(room) } }
        val state = rememberLazyListState()
        val leadingItems = listOf(isSearching, keepReading != null).count { it }
        val itemCount = { section: LibrarySection ->
            val index = sections.indexOfFirst { it.category.id == section.category.id }
            1 + if (isOpen(section)) boards.getOrNull(index)?.count?.coerceAtLeast(1) ?: 1 else 1
        }
        ReportVisibleCategory(
            sections = sections,
            leadingItems = leadingItems,
            firstVisibleItemIndex = { state.firstVisibleItemIndex },
            onCategoryVisible = onCategoryVisible,
            itemCount = itemCount,
        )

        FastScrollLazyColumn(
            state = state,
            thumbAllowed = { !hasLetters },
            contentPadding = contentPadding + PaddingValues(end = if (hasLetters) AlphabetBarRoom else 0.dp, bottom = 12.dp),
        ) {
            if (isSearching) {
                item(contentType = "search") {
                    GlobalSearchItem(searchQuery = searchQuery, onClick = onGlobalSearchClicked)
                }
            }
            if (keepReading != null) {
                item(contentType = "keep_reading") { Box(Modifier.padding(horizontal = 12.dp)) { keepReading() } }
            }
            sections.forEachIndexed { index, section ->
                val open = isOpen(section)
                val shelf = shelves[index]
                item(key = "header-${section.category.id}", contentType = "header") {
                    BoardHeader(
                        section = section,
                        isOpen = open,
                        onClick = {
                            val id = section.category.id
                            openIds = if (id in openIds) openIds.filter { it != id }.toLongArray() else openIds + id
                        }.takeIf { !isSearching && !isSingle && boards[index].count > 1 },
                    )
                }
                val book = @Composable { place: Int ->
                    val item = section.items[place]
                    val isReading = place == shelf.reading
                    Book(
                        item = item,
                        isFront = place in shelf.front,
                        leans = place == shelf.leaning,
                        isSelected = item.id in selection,
                        onClick = { onClick(section.category, item.libraryManga) },
                        onLongClick = { onLongClick(section.category, item.libraryManga) },
                        onContinue = when {
                            selection.isNotEmpty() || item.unreadCount <= 0 -> null
                            isReading -> ({ now.onContinue(item.libraryManga) })
                            else -> onClickContinueReading?.let { { it(item.libraryManga) } }
                        },
                    )
                }
                if (open) {
                    items(items = boards[index].rows.ifEmpty { listOf(emptyList()) }, contentType = { "board" }) { places ->
                        Row(
                            modifier = Modifier.board().padding(start = EdgePadding),
                            horizontalArrangement = Arrangement.spacedBy(BookGap),
                            verticalAlignment = Alignment.Bottom,
                        ) { places.forEach { book(it) } }
                    }
                } else {
                    item(key = "board-${section.category.id}", contentType = "moving_board") {
                        val row = rememberLazyListState()
                        DisposableEffect(row) {
                            rows[section.category.id] = row
                            onDispose { rows.remove(section.category.id) }
                        }
                        LazyRow(
                            state = row,
                            modifier = Modifier.board(),
                            contentPadding = PaddingValues(horizontal = EdgePadding),
                            horizontalArrangement = Arrangement.spacedBy(BookGap),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            itemsIndexed(items = section.items, contentType = { place, _ -> place in shelf.front }) { place, _ ->
                                book(place)
                            }
                        }
                    }
                }
            }
        }

        // Of the topmost shelf that is sorted by title
        val active by remember(sections, letters, leadingItems, boards, openIds, isSearching) {
            derivedStateOf {
                val visible = state.layoutInfo.visibleItemsInfo
                if (visible.isEmpty()) return@derivedStateOf -1
                val first = sections.sectionIndexAt(visible.first().index - leadingItems, itemCount)
                val last = sections.sectionIndexAt(visible.last().index - leadingItems, itemCount)
                (first..last).firstOrNull { letters.getOrNull(it)?.isNotEmpty() == true } ?: -1
            }
        }
        val section = sections.getOrNull(active) ?: return@BoxWithConstraints
        // The board below the name of this shelf
        val start = leadingItems + sections.take(active).sumOf(itemCount) + 1
        AlphabetBar(
            marks = letters[active],
            currentIndex = {
                if (isOpen(section)) {
                    boards[active].firstIn(state.firstVisibleItemIndex - start)
                } else {
                    rows[section.category.id]?.firstVisibleItemIndex ?: 0
                }
            },
            isScrolling = {
                if (isOpen(section)) state.isScrollInProgress else rows[section.category.id]?.isScrollInProgress == true
            },
            onLetter = {
                if (isOpen(section)) {
                    state.requestScrollToItem(start + boards[active].rowOf(it.index))
                } else {
                    rows[section.category.id]?.requestScrollToItem(it.index)
                }
            },
            modifier = Modifier.padding(contentPadding).padding(vertical = 12.dp),
        )
    }
}

private class Shelf(val items: List<LibraryItem>) {
    val reading = lastReadIn(items)
    val front = facingFront(items.size, reading)

    /** The last one, if there are others that hold it. */
    val leaning = items.lastIndex.takeIf { it >= 3 && it !in front }

    fun boards(room: Dp): SectionRows {
        val widths = items.mapIndexed { place, item ->
            BookGap + when (place) {
                in front -> CoverWidth + CoverGap * 2
                leaning -> item.spineWidth + LeaningRoom
                else -> item.spineWidth
            }
        }
        return SectionRows(
            rows = fillBoards(widths.map { it.value }, room = (room + BookGap).value).map { it.toList() },
            hasFeatured = false,
        )
    }
}

private val CoverGap = 4.dp
private val LeaningRoom = 24.dp
private val CoverHeight = (BOARD_ROOM - 2).dp
private val CoverWidth = CoverHeight * MangaCover.Book.ratio
private val LibraryItem.spineWidth get() = spineWidth(libraryManga.totalChapters).dp

/** The board the books stand on, from one side of the case to the other. */
@Composable
internal fun Modifier.board(height: Dp = BOARD_ROOM.dp): Modifier {
    val color = MaterialTheme.colorScheme.secondaryContainer
    val front = lerp(color, MaterialTheme.colorScheme.background, 0.35f)
    return fillMaxWidth().height(height + BoardHeight).drawBehind {
        val thick = BoardHeight.toPx()
        drawRect(
            brush = Brush.verticalGradient(listOf(color, front), startY = size.height - thick, endY = size.height),
            topLeft = Offset(0f, size.height - thick),
            size = Size(size.width, thick),
        )
    }.padding(bottom = BoardHeight)
}

@Composable
private fun BoardHeader(section: LibrarySection, isOpen: Boolean, onClick: (() -> Unit)?) {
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
            .padding(start = EdgePadding, end = EdgePadding, top = 16.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = section.category.visualName,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = section.items.size.toString(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.titleSmall,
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
    isFront: Boolean,
    leans: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onContinue: (() -> Unit)?,
) {
    val tap = Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    if (isFront) Front(item, isSelected, tap, onContinue) else Spine(item, leans, isSelected, tap)
}

@Composable
private fun Front(item: LibraryItem, isSelected: Boolean, tap: Modifier, onContinue: (() -> Unit)?) {
    val title = item.libraryManga.manga.title
    Box(
        modifier = Modifier
            .padding(horizontal = CoverGap)
            .size(CoverWidth, CoverHeight)
            .shadow(5.dp, BookShape)
            .background(MaterialTheme.colorScheme.surfaceVariant, BookShape)
            .then(tap)
            .semantics { contentDescription = title },
    ) {
        MangaCover.Book(
            data = item.coverData(),
            shape = BookShape,
            modifier = Modifier.fillMaxSize().alpha(if (isSelected) SELECTED_COVER_ALPHA else 1f),
        )
        SelectedFrame(isSelected)
        OtherBadges(item, Modifier.align(Alignment.TopStart).padding(6.dp))
        UnreadCircle(item, Modifier.align(Alignment.TopEnd).padding(6.dp))
        if (onContinue != null) RoundPlay(onContinue, Modifier.align(Alignment.BottomEnd).padding(6.dp))
    }
}

@Composable
internal fun BoxScope.SelectedFrame(isSelected: Boolean, shape: RoundedCornerShape = BookShape) {
    if (isSelected) Box(Modifier.matchParentSize().border(4.dp, MaterialTheme.colorScheme.primary, shape))
}

@Composable
internal fun RoundPlay(onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .size(size)
            .shadow(3.dp, CircleShape)
            .background(colors.primaryContainer, CircleShape)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = MaterialSymbols.RoundedFilled.PlayArrow,
            contentDescription = stringResource(MR.strings.action_resume),
            modifier = Modifier.size(size * 0.58f),
            tint = colors.onPrimaryContainer,
        )
    }
}

@Composable
private fun Spine(item: LibraryItem, leans: Boolean, isSelected: Boolean, tap: Modifier) {
    val manga = item.libraryManga.manga
    val color = spineColor(rememberCoverTone(manga), item.id)
    val width = item.spineWidth
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    Column(
        modifier = Modifier
            .then(if (leans) Modifier.leaning(isLtr) else Modifier)
            .size(width, bookHeight(item.id, BOARD_ROOM).dp)
            .then(if (isSelected) Modifier.border(4.dp, MaterialTheme.colorScheme.primary, BookShape) else Modifier)
            .alpha(if (isSelected) SELECTED_COVER_ALPHA else 1f)
            .spine(color)
            .then(tap)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.clip(RoundedCornerShape(4.dp)), horizontalAlignment = Alignment.CenterHorizontally) {
            DownloadsBadge(count = item.badges.downloadCount)
            CombinedBadge(isCombined = item.badges.isCombined)
            LanguageBadge(isLocal = item.badges.isLocal, sourceLanguage = item.badges.sourceLanguage)
        }
        Box(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            val style = MaterialTheme.typography.titleSmall
            Text(
                text = manga.title,
                modifier = Modifier.sideways(),
                autoSize = TextAutoSize.StepBased(10.sp, style.fontSize, 1.sp),
                color = Color.White,
                style = style.copy(lineHeight = 1.15.em),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        UnreadCircle(item)
    }
}

/** The back of a book that is bound in cloth of this [color]: round, with lines pressed into it. */
internal fun Modifier.spine(color: Color): Modifier = clip(BookShape).drawWithContent {
    drawRect(color)
    val line = Color.White.copy(alpha = 0.28f)
    listOf(7.dp, 10.dp).forEach {
        val y = it.toPx()
        drawLine(line, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        drawLine(line, Offset(0f, size.height - y), Offset(size.width, size.height - y), 1.dp.toPx())
    }
    drawRect(
        Brush.horizontalGradient(
            0f to Color.Black.copy(alpha = 0.28f),
            0.14f to Color.White.copy(alpha = 0.16f),
            0.4f to Color.Transparent,
            1f to Color.Black.copy(alpha = 0.3f),
        ),
    )
    drawContent()
}

/** Against the book before it, as the last one on a board does. */
private fun Modifier.leaning(isLtr: Boolean) = padding(start = LeaningRoom - 4.dp, end = 4.dp).graphicsLayer {
    rotationZ = if (isLtr) -6f else 6f
    transformOrigin = TransformOrigin(if (isLtr) 0f else 1f, 1f)
}

/** Read from the top down, as on the back of a book. */
private fun Modifier.sideways() = layout { measurable, constraints ->
    val text = measurable.measure(Constraints(maxWidth = constraints.maxHeight, maxHeight = constraints.maxWidth))
    layout(text.height, text.width) {
        text.placeWithLayer((text.height - text.width) / 2, (text.width - text.height) / 2) { rotationZ = 90f }
    }
}
