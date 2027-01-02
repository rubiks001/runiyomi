package runiyomi.layout

import android.text.format.DateFormat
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import eu.kanade.presentation.library.components.ContinueReadingButton
import eu.kanade.presentation.library.components.GlobalSearchItem
import eu.kanade.presentation.library.components.LibrarySection
import eu.kanade.presentation.library.components.LibrarySectionHeader
import eu.kanade.presentation.library.components.ReportVisibleCategory
import eu.kanade.presentation.manga.components.CoverPlaceholderColor
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.util.rememberResourceBitmapPainter
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.library.LibraryItem
import runiyomi.extension.lostSource
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.FastScrollLazyColumn
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.plus
import tachiyomi.presentation.core.util.selectedBackground
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val EdgePadding = 20.dp
private val ColumnWidth = 360.dp

/** At least, as the title and the button are on it. */
private val CoverHeight = 168.dp
private val Square = RoundedCornerShape(0.dp)

/** The thick line below headlines. */
internal val headRule = 5.dp

/** The library as a magazine: what the user is reading is the cover story, the rest is its list of contents. */
@Composable
internal fun MagazineLibrary(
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

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val perRow = (maxWidth / ColumnWidth).toInt().coerceAtLeast(1)
        val coverHeight = (maxWidth * 0.66f).coerceAtMost(maxHeight * 0.5f).coerceAtLeast(CoverHeight)
        val storyWidth = maxWidth - 56.dp
        val issues = remember(sections, now.showsReading, perRow) {
            sections.map { Issue(it.visibleItems, now.featuredIn(it.visibleItems), perRow) }
        }
        val rows = remember(issues) { issues.map { it.rows } }
        val state = rememberLazyListState()
        val hasDate = !isSearching
        val headerSize = if (showHeaders) 1 else 0
        if (showHeaders) {
            ReportVisibleCategory(
                sections = sections,
                leadingItems = 1,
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
            contentPadding = contentPadding + PaddingValues(bottom = 12.dp),
        ) {
            item(contentType = "top") {
                if (hasDate) {
                    DateLine(now)
                } else {
                    GlobalSearchItem(searchQuery = searchQuery.orEmpty(), onClick = onGlobalSearchClicked)
                }
            }
            sections.forEachIndexed { index, section ->
                if (showHeaders) {
                    item(contentType = "library_header") {
                        Box(Modifier.padding(top = 8.dp).topRule(headRule)) {
                            LibrarySectionHeader(section, null, onClick = { onHeaderClick(section.category) })
                        }
                    }
                }
                val issue = issues[index]
                itemsIndexed(
                    items = issue.rows.rows,
                    contentType = { row, _ -> if (row == 0 && issue.featured != null) "story" else "contents" },
                ) { row, places ->
                    val item = section.visibleItems[places.first()]
                    if (row == 0 && issue.featured != null) {
                        CoverStory(
                            item = item,
                            note = item.whereStopped(now),
                            height = coverHeight,
                            titleWidth = storyWidth,
                            isSelected = item.id in selection,
                            onClick = { onClick(section.category, item.libraryManga) },
                            onLongClick = { onLongClick(section.category, item.libraryManga) },
                            onContinue = { now.onContinue(item.libraryManga) }.takeIf { selection.isEmpty() },
                        )
                        return@itemsIndexed
                    }
                    Row(Modifier.padding(end = if (hasLetters) AlphabetBarRoom else 0.dp)) {
                        places.forEach { place ->
                            val entry = section.visibleItems[place]
                            Entry(
                                item = entry,
                                isSelected = entry.id in selection,
                                onClick = { onClick(section.category, entry.libraryManga) },
                                onLongClick = { onLongClick(section.category, entry.libraryManga) },
                                onContinue = onClickContinueReading?.takeIf { entry.unreadCount > 0 }
                                    ?.let { { it(entry.libraryManga) } },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(perRow - places.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        RowLetters(
            sections = sections,
            letters = letters,
            rows = rows,
            leadingItems = 1,
            headerSize = headerSize,
            state = state,
            contentPadding = contentPadding,
        )
    }
}

private class Issue(items: List<LibraryItem>, val featured: Int?, perRow: Int) {
    val rows = SectionRows(
        rows = listOfNotNull(featured?.let(::listOf)) + (items.indices - setOfNotNull(featured)).chunked(perRow),
        hasFeatured = featured != null,
    )
}

/** The day, as on the front page of a newspaper, and what is new. */
@Composable
private fun DateLine(now: LibraryNow) {
    val locale = LocalLocale.current.platformLocale
    val today = LocalDate.now()
    val date = remember(locale, today) {
        today.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), locale))
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = EdgePadding),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = date,
            modifier = Modifier.padding(vertical = 9.dp).weight(1f),
            style = MaterialTheme.typography.labelMedium,
        )
        if (now.newChapters > 0) {
            Text(
                text = pluralStringResource(MR.plurals.notification_chapters_generic, now.newChapters, now.newChapters),
                modifier = Modifier
                    .clickable(role = Role.Button, onClick = now.onShowNew)
                    .heightIn(min = 40.dp)
                    .wrapContentHeight()
                    .padding(start = 12.dp),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun CoverStory(
    item: LibraryItem,
    note: String,
    height: Dp,
    titleWidth: Dp,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onContinue: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val cover = item.coverData()
    Column(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(bottom = 16.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(height)) {
            AsyncImage(
                model = cover,
                placeholder = ColorPainter(CoverPlaceholderColor),
                error = rememberResourceBitmapPainter(id = R.drawable.cover_error),
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(if (isSelected) SELECTED_COVER_ALPHA else 1f)
                    .lostSource(cover),
                alignment = BiasAlignment(0f, -0.4f),
                contentScale = ContentScale.Crop,
            )
            SelectedFrame(isSelected, Square)
            OtherBadges(item, Modifier.align(Alignment.TopStart).padding(start = EdgePadding, top = 16.dp))
            if (onContinue != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                        .background(colors.primaryContainer)
                        .clickable(role = Role.Button, onClick = onContinue)
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = item.continueLabel(),
                        color = colors.onPrimaryContainer,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                    )
                }
            }
            // The page reaches into the picture
            Text(
                text = item.libraryManga.manga.title,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .widthIn(max = titleWidth)
                    .background(colors.background)
                    .padding(start = EdgePadding, end = EdgePadding, top = 12.dp),
                style = MaterialTheme.typography.headlineMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (note.isNotEmpty()) {
            Text(
                text = note,
                modifier = Modifier.padding(start = EdgePadding, end = EdgePadding, top = 4.dp),
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** What is left to read as a number, like the page in a list of contents. */
@Composable
private fun Entry(
    item: LibraryItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onContinue: (() -> Unit)?,
    modifier: Modifier,
) {
    val manga = item.libraryManga
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .selectedBackground(isSelected)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .topRule(1.dp, EdgePadding)
            .padding(start = EdgePadding, end = EdgePadding, top = 11.dp, bottom = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (item.badges.showsUnread) {
            val style = MaterialTheme.typography.displaySmall
            Text(
                text = twoDigits(item.badges.unreadCount),
                modifier = Modifier.width(56.dp),
                color = if (item.badges.unreadCount > 0) colors.primary else colors.outline.copy(alpha = 0.55f),
                autoSize = TextAutoSize.StepBased(16.sp, style.fontSize, 1.sp),
                style = style,
                textAlign = TextAlign.Start,
                maxLines = 1,
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = manga.manga.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (manga.isBegun) {
                        stringResource(MR.strings.library_read_progress, manga.readCount, manga.totalChapters)
                    } else {
                        stringResource(MR.strings.spotlight_not_started)
                    },
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
                OtherBadges(item)
            }
        }
        if (onContinue != null) ContinueReadingButton(size = 36.dp, iconSize = 22.dp, onClick = onContinue)
        MangaCover.Book(data = item.coverData(), modifier = Modifier.width(44.dp), shape = Square)
    }
}

/** A line from the text, across the page. */
@Composable
internal fun Modifier.topRule(thickness: Dp, inset: Dp = 0.dp): Modifier {
    val color = lineColor
    return drawBehind {
        val y = thickness.toPx() / 2
        drawLine(color, Offset(inset.toPx(), y), Offset(size.width - inset.toPx(), y), thickness.toPx())
    }
}

/** The name of a tab at the top of its page. */
internal val AppLayout.headStyle: TextStyle
    @Composable get() = MaterialTheme.typography.run {
        if (this@headStyle == AppLayout.MAGAZINE) displaySmall.copy(fontSize = 42.sp, lineHeight = 46.sp) else headlineMedium
    }

/** Gets smaller instead of being cut off where it is as large as in Magazine. Null for all others. */
@Composable
internal fun headSize(): TextAutoSize? {
    val size = LocalTextStyle.current.fontSize
    if (LocalAppLayout.current != AppLayout.MAGAZINE || !size.isSp || size.value < 40f) return null
    return TextAutoSize.StepBased(18.sp, size, 1.sp)
}

/** The thick line below the name of a page. */
@Composable
internal fun Modifier.headline(): Modifier {
    val color = lineColor
    return drawWithContent {
        drawContent()
        drawRect(color, Offset(0f, size.height - headRule.toPx()), size.copy(height = headRule.toPx()))
    }
}
