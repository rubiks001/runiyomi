package runiyomi.layout

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.library.components.ContinueReadingButton
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.tachiyomi.ui.library.LibraryItem
import kotlin.time.Instant
import kotlinx.coroutines.flow.collectLatest
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.clickableNoIndication

/** What the library starts with in the Spotlight layout. */
internal class SpotlightPicks<T>(
    /** Up to five to go on with. Or to begin with, for someone who hasn't read anything yet. */
    val onStage: List<T>,
    /** Got chapters since they were last read. */
    val news: List<T>,
    val notStarted: List<T>,
)

internal fun <T> pickForSpotlight(items: List<T>, manga: (T) -> LibraryManga): SpotlightPicks<T> {
    val unread = items.distinctBy { manga(it).id }.filter { manga(it).unreadCount > 0 }
    val (started, notStarted) = unread.partition { manga(it).isBegun }
    val fresh = notStarted.sortedByDescending { manga(it).manga.favoriteAt ?: Instant.DISTANT_PAST }
    val onStage = started
        .filter { manga(it).lastRead != null }
        .sortedByDescending { manga(it).lastRead }
        .take(ON_STAGE)
        .ifEmpty { fresh.take(ON_STAGE) }
    // In a small library everything is on the screen anyway
    if (items.size < MIN_FOR_ROWS) return SpotlightPicks(onStage, emptyList(), emptyList())
    val shown = onStage.mapTo(mutableSetOf()) { manga(it).id }
    return SpotlightPicks(
        onStage = onStage,
        news = started
            .filter { manga(it).id !in shown && manga(it).hasNewChapters }
            .sortedByDescending { manga(it).chapterFetchedAt }
            .take(IN_ROW),
        notStarted = fresh.filter { manga(it).id !in shown }.take(IN_ROW),
    )
}

/** What to go on with in one category, the last one that was opened first. */
internal fun <T> readingIn(items: List<T>, manga: (T) -> LibraryManga): List<T> = items
    .filter { manga(it).unreadCount > 0 && manga(it).lastRead != null }
    .sortedByDescending { manga(it).lastRead }
    .take(ON_STAGE)

/** A chapter that was opened but not finished counts too. */
internal val LibraryManga.isBegun get() = hasStarted || lastRead != null

private const val ON_STAGE = 5
private const val IN_ROW = 12
private const val MIN_FOR_ROWS = 9

private val CoverWidth = 148.dp
private val CoverHeight = CoverWidth * 3 / 2
private val CoverTop = 22.dp
private val StageHeight = 276.dp

/** Below the cover, for the dots. */
private val StageBottom = StageHeight - CoverTop - CoverHeight

/** The stage and the rows at the top of the library. While there is a [selection] a tap adds to it, as it does below. */
@Composable
internal fun SpotlightTop(
    picks: SpotlightPicks<LibraryItem>,
    reading: Map<Long, KeepReading>,
    selection: Set<Long>,
    onSelect: (LibraryManga) -> Unit,
    onOpen: (LibraryManga) -> Unit,
    onContinue: (LibraryManga) -> Unit,
) {
    val onTap = if (selection.isEmpty()) onOpen else onSelect
    Column(Modifier.padding(bottom = 8.dp)) {
        if (picks.onStage.isNotEmpty()) Stage(picks.onStage, reading, selection, onSelect, onTap, onContinue)
        CoverRow(stringResource(MR.strings.spotlight_new_chapters), picks.news, selection, onSelect, onTap)
        CoverRow(stringResource(MR.strings.spotlight_not_started), picks.notStarted, selection, onSelect, onTap)
    }
}

@Composable
private fun Modifier.selectedCover(isSelected: Boolean, shape: Shape): Modifier {
    if (!isSelected) return this
    val color = MaterialTheme.colorScheme.primary
    return drawWithContent {
        drawContent()
        val outline = shape.createOutline(size, layoutDirection, this)
        drawOutline(outline, color.copy(alpha = 0.3f))
        drawOutline(outline, color, style = Stroke(5.dp.toPx()))
    }
}

/** Swiping brings on the next manga, and the glow swings over to it. */
@Composable
private fun Stage(
    items: List<LibraryItem>,
    reading: Map<Long, KeepReading>,
    selection: Set<Long>,
    onSelect: (LibraryManga) -> Unit,
    onTap: (LibraryManga) -> Unit,
    onContinue: (LibraryManga) -> Unit,
) {
    val pager = rememberPagerState { items.size }
    WhenFirstChanges(items.first().id) { pager.scrollToPage(0) }
    val current = items[pager.currentPage.coerceAtMost(items.lastIndex)]
    val colors = stageColors(rememberCoverTone(current.libraryManga.manga))
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr

    // How far the glow is from where the cover stands at rest, in pages
    val swing = remember { Animatable(0f) }
    LaunchedEffect(pager) {
        snapshotFlow { -pager.currentPageOffsetFraction }.collectLatest {
            swing.animateTo(it, spring(dampingRatio = 0.5f, stiffness = 260f))
        }
    }
    var hasAppeared by rememberSaveable { mutableStateOf(false) }
    val power = remember { Animatable(if (hasAppeared) 1f else 0f) }
    LaunchedEffect(Unit) {
        power.animateTo(1f, tween(700))
        hasAppeared = true
    }

    BoxWithConstraints(Modifier.padding(horizontal = 4.dp, vertical = 8.dp).fillMaxWidth()) {
        // In the middle where there is more room than it takes
        val start = maxOf(20.dp, (maxWidth - 480.dp) / 2)
        // Large letters need more room below the title
        val height = StageHeight * LocalDensity.current.fontScale.coerceIn(1f, 1.5f).let { (it + 2f) / 3f }
        Box(
            Modifier
                .fillMaxWidth()
                .height(height)
                .clip(MaterialTheme.shapes.extraLarge)
                .stage(
                    colors = colors,
                    center = {
                        val x = (start + CoverWidth / 2).toPx() + swing.value * size.width
                        Offset(if (isLtr) x else size.width - x, (CoverTop + CoverHeight / 2).toPx())
                    },
                    radius = { 210.dp.toPx() },
                    power = { power.value },
                ),
        ) {
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize(),
                // It can still ask for the pages there were before a filter or a refresh left fewer
                key = { items.getOrNull(it)?.id ?: -1L - it },
                beyondViewportPageCount = 1,
            ) { page ->
                val item = items.getOrNull(page) ?: return@HorizontalPager
                OnStage(
                    item = item,
                    reading = reading[item.id],
                    isSelected = item.id in selection,
                    enabled = selection.isEmpty(),
                    colors = colors,
                    onSelect = { onSelect(item.libraryManga) },
                    onTap = { onTap(item.libraryManga) },
                    onContinue = { onContinue(item.libraryManga) },
                    modifier = Modifier.padding(start = start, end = maxOf(16.dp, start)),
                )
            }
            if (items.size > 1) {
                Row(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    repeat(items.size) {
                        val isCurrent = it == pager.currentPage
                        Box(
                            Modifier
                                .size(width = if (isCurrent) 18.dp else 6.dp, height = 6.dp)
                                .background(
                                    color = if (isCurrent) colors.accent else colors.text.copy(alpha = 0.25f),
                                    shape = CircleShape,
                                ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OnStage(
    item: LibraryItem,
    reading: KeepReading?,
    isSelected: Boolean,
    enabled: Boolean,
    colors: StageColors,
    onSelect: () -> Unit,
    onTap: () -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier,
) {
    val manga = item.libraryManga
    Row(modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        MangaCover.Book(
            data = item.coverData(),
            modifier = Modifier
                .padding(top = CoverTop)
                .width(CoverWidth)
                .shadow(10.dp, StageCoverShape)
                .background(colors.back)
                .selectedCover(isSelected, StageCoverShape)
                .combinedClickable(role = Role.Button, onLongClick = onSelect, onClick = onTap),
            shape = StageCoverShape,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clickableNoIndication(onLongClick = onSelect, onClick = onTap)
                .padding(top = CoverTop, bottom = StageBottom),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        ) {
            Text(
                text = manga.manga.title,
                modifier = Modifier.weight(1f, fill = false),
                color = colors.text,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            if (reading != null) {
                Text(
                    text = reading.progress.joinToString(" • "),
                    color = colors.text.copy(alpha = 0.75f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (manga.hasStarted) {
                Box(
                    Modifier.fillMaxWidth().height(4.dp).clip(CircleShape)
                        .background(colors.text.copy(alpha = 0.16f))
                        .readPart(manga, colors.accent),
                )
            }
            Text(
                text = stringResource(MR.strings.library_read_progress, manga.readCount, manga.totalChapters),
                color = colors.text.copy(alpha = 0.75f),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
            )
            StagePill(
                text = stringResource(
                    when {
                        manga.isBegun -> MR.strings.layout_continue
                        item.hasEpisodes -> MR.strings.layout_start_watching
                        else -> MR.strings.layout_start_reading
                    },
                ),
                colors = colors,
                enabled = enabled,
                onClick = onContinue,
            )
        }
    }
}

private val StageCoverShape = RoundedCornerShape(8.dp)

@Composable
private fun StagePill(text: String, colors: StageColors, enabled: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(colors.button)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 46.dp)
            .padding(start = 14.dp, end = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(MaterialSymbols.RoundedFilled.PlayArrow, null, Modifier.size(22.dp), colors.onButton)
        Text(
            text = text,
            color = colors.onButton,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Fills as much of the line as was read. */
private fun Modifier.readPart(manga: LibraryManga, color: Color) = drawBehind {
    if (manga.totalChapters <= 0) return@drawBehind
    val width = size.width * (manga.readCount.toFloat() / manga.totalChapters).coerceIn(0f, 1f)
    val left = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width - width
    drawRoundRect(color, Offset(left, 0f), Size(width, size.height), CornerRadius(size.height / 2))
}

@Composable
private fun CoverRow(
    title: String,
    items: List<LibraryItem>,
    selection: Set<Long>,
    onSelect: (LibraryManga) -> Unit,
    onTap: (LibraryManga) -> Unit,
) {
    if (items.isEmpty()) return
    Text(
        text = title,
        modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 14.dp, bottom = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleLarge,
    )
    LazyRow(
        modifier = Modifier.toTheEdges(8.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Without keys, or the row would move along with its first cover when others come before that one
        items(items, contentType = { "cover" }) { item ->
            Column(
                Modifier
                    .width(104.dp)
                    .clip(RowCoverShape)
                    .combinedClickable(
                        onLongClick = { onSelect(item.libraryManga) },
                        onClick = { onTap(item.libraryManga) },
                    ),
            ) {
                Box {
                    MangaCover.Book(
                        data = item.coverData(),
                        modifier = Modifier.fillMaxWidth().selectedCover(item.id in selection, RowCoverShape),
                        shape = RowCoverShape,
                    )
                    UnreadCircle(item, Modifier.align(Alignment.TopEnd).padding(6.dp))
                }
                Text(
                    text = item.libraryManga.manga.title,
                    modifier = Modifier.padding(top = 6.dp, bottom = 4.dp, start = 2.dp, end = 2.dp),
                    style = MaterialTheme.typography.labelMedium,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Lets covers slide out of the screen and not behind the space at the sides of the library. */
private fun Modifier.toTheEdges(space: Dp) = layout { measurable, constraints ->
    val more = space.roundToPx()
    val row = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth + more * 2))
    layout(constraints.maxWidth, row.height) { row.place(-more, 0) }
}

private val RowCoverShape = RoundedCornerShape(12.dp)

/** A cover with a line along its lower edge for how much of it was read. */
@Composable
internal fun SpotlightCell(
    item: LibraryItem,
    showTitle: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onContinue: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    Column(
        Modifier
            .clip(shape)
            .background(if (isSelected) colors.secondaryContainer else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(4.dp),
    ) {
        Box(Modifier.clip(shape)) {
            MangaCover.Book(
                data = item.coverData(),
                modifier = Modifier.fillMaxWidth().alpha(if (isSelected) SELECTED_COVER_ALPHA else 1f),
                shape = shape,
            )
            if (isSelected) Box(Modifier.matchParentSize().border(4.dp, colors.primary, shape))
            OtherBadges(item, Modifier.align(Alignment.TopStart).padding(8.dp))
            UnreadCircle(item, Modifier.align(Alignment.TopEnd).padding(8.dp))
            if (onContinue != null) {
                ContinueReadingButton(
                    size = 32.dp,
                    iconSize = 20.dp,
                    onClick = onContinue,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 14.dp),
                )
            }
            if (item.libraryManga.hasStarted) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(6.dp)
                        .background(colors.surface.copy(alpha = 0.8f))
                        .readPart(item.libraryManga, colors.primaryContainer),
                )
            }
        }
        if (showTitle) {
            Text(
                text = item.libraryManga.manga.title,
                modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 6.dp, bottom = 2.dp),
                style = MaterialTheme.typography.titleSmall,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
