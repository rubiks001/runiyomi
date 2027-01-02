package runiyomi.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import eu.kanade.presentation.library.components.GlobalSearchItem
import eu.kanade.presentation.library.components.LibrarySection
import eu.kanade.presentation.library.components.LibrarySectionHeader
import eu.kanade.presentation.library.components.ReportVisibleCategory
import eu.kanade.presentation.manga.components.CoverPlaceholderColor
import eu.kanade.presentation.util.rememberResourceBitmapPainter
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.library.LibraryItem
import runiyomi.extension.lostSource
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.FastScrollLazyColumn
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.plus

private val Gap = 8.dp
private val EdgePadding = 12.dp
internal val TileShape = RoundedCornerShape(18.dp)

/** Wide enough for one more arrangement of tiles next to the other. */
private val BlockWidth = 400.dp

/** Covers as tiles of different sizes. The biggest one is what the user is reading. */
@Composable
internal fun MosaicLibrary(
    sections: List<LibrarySection>,
    showHeaders: Boolean,
    contentPadding: PaddingValues,
    selection: Set<Long>,
    onClick: (Category, LibraryManga) -> Unit,
    onLongClick: (Category, LibraryManga) -> Unit,
    onClickContinueReading: ((LibraryManga) -> Unit)?,
    searchQuery: String?,
    onGlobalSearchClicked: () -> Unit,
    onHeaderClick: (Category) -> Unit,
    onCategoryVisible: (Category) -> Unit,
) {
    val now = LocalLibraryNow.current
    val isSearching = !searchQuery.isNullOrEmpty()
    val showLetters = showsLetters()
    val letters = remember(sections, showLetters) {
        sections.map { section ->
            if (showLetters) findLetters(section.visibleItems.map { it.libraryManga.manga.title }) else emptyList()
        }
    }
    val hasLetters = letters.any { it.isNotEmpty() }
    val hasNews = now.showsReading && now.newChapters > 0

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = maxWidth - EdgePadding * 2 - if (hasLetters) AlphabetBarRoom else 0.dp
        val perRow = ((width + Gap) / (BlockWidth + Gap)).toInt().coerceAtLeast(1)
        val blockWidth = (width - Gap * (perRow - 1)) / perRow
        val mosaics = remember(sections, now.showsReading, hasNews, perRow) {
            sections.mapIndexed { index, section ->
                val featured = now.featuredIn(section.visibleItems)
                // The new chapters are those of all categories, so once is enough
                Mosaic(section.visibleItems, featured, hasNews && index == 0, perRow)
            }
        }
        val rows = remember(mosaics) { mosaics.map { it.rows } }
        val state = rememberLazyListState()
        val leadingItems = if (isSearching) 1 else 0
        val headerSize = if (showHeaders) 1 else 0
        if (showHeaders) {
            ReportVisibleCategory(
                sections = sections,
                leadingItems = leadingItems,
                firstVisibleItemIndex = { state.firstVisibleItemIndex },
                onCategoryVisible = onCategoryVisible,
                itemCount = { section ->
                    1 + (rows.getOrNull(sections.indexOfFirst { it.category.id == section.category.id })?.count ?: 0)
                },
            )
        }

        FastScrollLazyColumn(
            state = state,
            thumbAllowed = { !hasLetters },
            contentPadding = contentPadding + PaddingValues(
                start = EdgePadding,
                end = EdgePadding + if (hasLetters) AlphabetBarRoom else 0.dp,
                top = 4.dp,
                bottom = 4.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(Gap),
        ) {
            if (isSearching) {
                item(contentType = "search") {
                    GlobalSearchItem(searchQuery = searchQuery, onClick = onGlobalSearchClicked)
                }
            }
            sections.forEachIndexed { index, section ->
                if (showHeaders) {
                    item(contentType = "library_header") {
                        LibrarySectionHeader(section, null, onClick = { onHeaderClick(section.category) })
                    }
                }
                val mosaic = mosaics[index]
                items(items = mosaic.blocks, contentType = { it.first().shape }) { blocks ->
                    Row(
                        // Next to each other all of them are as high
                        Modifier.height(blockWidth * if (perRow == 1) blocks.single().shape.ratio else 0.68f),
                        horizontalArrangement = Arrangement.spacedBy(Gap),
                    ) {
                        blocks.forEach { block ->
                            Box(Modifier.weight(1f)) {
                                MosaicTiles(block.shape, { News(now) }) { tile, size ->
                                    val place = mosaic.order[block.start + tile]
                                    val item = section.visibleItems[place]
                                    val isFeatured = place == mosaic.featured
                                    LibraryTile(
                                        item = item,
                                        size = size,
                                        note = if (isFeatured) item.whereStopped(now) else null,
                                        isSelected = item.id in selection,
                                        onClick = { onClick(section.category, item.libraryManga) },
                                        onLongClick = { onLongClick(section.category, item.libraryManga) },
                                        onContinue = when {
                                            selection.isNotEmpty() || item.unreadCount <= 0 -> null
                                            isFeatured -> ({ now.onContinue(item.libraryManga) })
                                            else -> onClickContinueReading?.let { { it(item.libraryManga) } }
                                        },
                                    )
                                }
                            }
                        }
                        repeat(perRow - blocks.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        RowLetters(
            sections = sections,
            letters = letters,
            rows = rows,
            leadingItems = leadingItems,
            headerSize = headerSize,
            state = state,
            contentPadding = contentPadding,
        )
    }
}

private class Mosaic(items: List<LibraryItem>, val featured: Int?, hasNews: Boolean, perRow: Int) {
    val order = featuredFirst(items, featured)
    val blocks = mosaicBlocks(items.size, hasStage = featured != null, hasNews = hasNews).chunked(perRow)
    val rows = SectionRows(
        rows = blocks.map { row ->
            row.flatMap { block -> (block.start until block.start + block.shape.tiles).map(order::get) }
        },
        hasFeatured = featured != null,
    )
}

private enum class TileSize { BIG, MEDIUM, SMALL }

/** @param tile the one at a place of [shape]. */
@Composable
private fun MosaicTiles(
    shape: MosaicShape,
    news: @Composable () -> Unit,
    tile: @Composable (place: Int, size: TileSize) -> Unit,
) {
    val gap = Arrangement.spacedBy(Gap)

    @Composable
    fun Side(wide: Int) = Column(Modifier.fillMaxSize(), verticalArrangement = gap) {
        Box(Modifier.weight(1f)) { tile(wide, TileSize.MEDIUM) }
        Row(Modifier.weight(1f), horizontalArrangement = gap) {
            Box(Modifier.weight(1f)) { tile(wide + 1, TileSize.SMALL) }
            Box(Modifier.weight(1f)) { tile(wide + 2, TileSize.SMALL) }
        }
    }
    Row(Modifier.fillMaxSize(), horizontalArrangement = gap) {
        when (shape) {
            MosaicShape.STAGE, MosaicShape.STAGE_WITH_NEWS, MosaicShape.STAGE_ALONE -> {
                Box(Modifier.weight(2f)) { tile(0, TileSize.BIG) }
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = gap) {
                    if (shape == MosaicShape.STAGE) {
                        Box(Modifier.weight(1f)) { tile(1, TileSize.SMALL) }
                        Box(Modifier.weight(1f)) { tile(2, TileSize.SMALL) }
                    } else {
                        Box(Modifier.weight(2f)) { news() }
                        if (shape == MosaicShape.STAGE_WITH_NEWS) Box(Modifier.weight(3f)) { tile(1, TileSize.MEDIUM) }
                    }
                }
            }
            MosaicShape.LEFT -> {
                Box(Modifier.weight(1f)) { Side(wide = 0) }
                Box(Modifier.weight(1f)) { tile(3, TileSize.MEDIUM) }
            }
            MosaicShape.RIGHT -> {
                Box(Modifier.weight(1f)) { tile(0, TileSize.MEDIUM) }
                Box(Modifier.weight(1f)) { Side(wide = 1) }
            }
            MosaicShape.TRIO, MosaicShape.PAIR, MosaicShape.WIDE -> repeat(shape.tiles) {
                Box(Modifier.weight(1f)) { tile(it, if (shape == MosaicShape.TRIO) TileSize.SMALL else TileSize.MEDIUM) }
            }
        }
    }
}

/** How many chapters came since Updates was last opened, which a tap does. */
@Composable
private fun News(now: LibraryNow) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(TileShape)
            .background(colors.primaryContainer)
            .clickable(onClick = now.onShowNew)
            .padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        val style = MaterialTheme.typography.displayMedium
        Text(
            text = now.newChapters.toString(),
            color = colors.onPrimaryContainer,
            autoSize = TextAutoSize.StepBased(20.sp, style.fontSize, 1.sp),
            style = style.copy(lineHeight = style.fontSize),
            maxLines = 1,
        )
        Text(
            text = stringResource(MR.strings.spotlight_new_chapters),
            color = colors.onPrimaryContainer,
            autoSize = tabLabelSize(MaterialTheme.typography.titleSmall),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** @param note below the title, for the one that is being read. */
@Composable
private fun LibraryTile(
    item: LibraryItem,
    size: TileSize,
    note: String?,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onContinue: (() -> Unit)?,
) {
    val cover = item.coverData()
    val margin = if (size == TileSize.SMALL) 8.dp else 12.dp
    Box(
        Modifier.fillMaxSize().clip(TileShape).combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        AsyncImage(
            model = cover,
            placeholder = ColorPainter(CoverPlaceholderColor),
            error = rememberResourceBitmapPainter(id = R.drawable.cover_error),
            contentDescription = null,
            modifier = Modifier
                .fillMaxSize()
                .alpha(if (isSelected) SELECTED_COVER_ALPHA else 1f)
                .lostSource(cover),
            // Faces are rather in the upper part of a cover
            alignment = BiasAlignment(0f, -0.4f),
            contentScale = ContentScale.Crop,
        )
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(CoverShade)
                .padding(start = margin, end = margin, top = 36.dp, bottom = margin),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = item.libraryManga.manga.title,
                    color = Color.White,
                    style = when (size) {
                        TileSize.BIG -> MaterialTheme.typography.titleLarge
                        TileSize.MEDIUM -> MaterialTheme.typography.titleSmall
                        TileSize.SMALL -> MaterialTheme.typography.labelSmall
                    },
                    maxLines = if (size == TileSize.BIG) 3 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!note.isNullOrEmpty()) {
                    Text(
                        text = note,
                        color = Color.White,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (onContinue != null) RoundPlay(onContinue, size = size.playSize)
        }
        SelectedFrame(isSelected, TileShape)
        OtherBadges(item, Modifier.align(Alignment.TopStart).padding(margin))
        UnreadCircle(item, Modifier.align(Alignment.TopEnd).padding(margin))
    }
}

private val TileSize.playSize: Dp
    get() = when (this) {
        TileSize.BIG -> 52.dp
        TileSize.MEDIUM -> 40.dp
        TileSize.SMALL -> 32.dp
    }
