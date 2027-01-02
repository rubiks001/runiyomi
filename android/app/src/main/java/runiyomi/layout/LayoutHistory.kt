package runiyomi.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Precision
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.util.formatChapterNumber
import eu.kanade.tachiyomi.util.lang.toTimestampString
import java.time.format.DateTimeFormatter
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.Favorite
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import runiyomi.extension.lostSource
import tachiyomi.domain.history.model.HistoryWithRelations
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/**
 * One manga in the history, in every layout but Classic. All of them have the same buttons: the cover opens the manga's
 * page, anywhere else goes on reading.
 *
 * @param isFirst of its day.
 * @param isLast of its day.
 */
@Composable
internal fun LayoutHistoryItem(
    layout: AppLayout,
    history: HistoryWithRelations,
    timeFormatter: DateTimeFormatter,
    isFirst: Boolean,
    isLast: Boolean,
    onClickCover: () -> Unit,
    onClickResume: () -> Unit,
    onClickDelete: () -> Unit,
    onClickFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val time = remember(timeFormatter, history.readAt) { history.readAt?.toTimestampString(timeFormatter).orEmpty() }
    val chapter = history.chapterNumber.takeIf { it > -1 }
        ?.let { stringResource(MR.strings.display_mode_chapter, formatChapterNumber(it)) }
    val entry = HistoryEntry(history, chapter, time, onClickCover)
    val actions = @Composable {
        if (!history.coverData.isMangaFavorite) {
            IconButton(onClick = onClickFavorite) {
                Icon(MaterialSymbols.Rounded.Favorite, stringResource(MR.strings.add_to_library))
            }
        }
        IconButton(onClick = onClickDelete) {
            Icon(MaterialSymbols.Rounded.Delete, stringResource(MR.strings.action_delete))
        }
    }
    val resume = Modifier.clickable(onClickLabel = stringResource(MR.strings.action_resume), onClick = onClickResume)
    when (layout) {
        AppLayout.CLASSIC, AppLayout.PANELS -> PanelEntry(entry, resume, modifier, actions)
        AppLayout.SPOTLIGHT -> StageEntry(entry, resume, modifier, actions)
        AppLayout.SHELF -> ShelfEntry(entry, resume, modifier, actions)
        AppLayout.POSTER -> PosterEntry(entry, resume, modifier, actions)
        AppLayout.INDEX -> TimelineEntry(entry, isFirst, isLast, resume, modifier, actions)
        AppLayout.DECK -> DeckEntry(entry, resume, modifier, actions)
        AppLayout.GLASS -> GlassEntry(entry, resume, modifier, actions)
        AppLayout.BOOKCASE -> LyingEntry(entry, resume, modifier, actions)
        AppLayout.MOSAIC -> TilesEntry(entry, resume, modifier, actions)
        AppLayout.MAGAZINE -> ContentsEntry(entry, isFirst, resume, modifier, actions)
    }
}

private class HistoryEntry(
    val history: HistoryWithRelations,
    val chapter: String?,
    val time: String,
    val onClickCover: () -> Unit,
) {
    val title get() = history.title
    val cover get() = history.coverData
    val subtitle get() = listOfNotNull(chapter, time.ifEmpty { null }).joinToString(" • ")
}

/** A panel of a manga page, with the cover cut at an angle. */
@Composable
private fun PanelEntry(entry: HistoryEntry, resume: Modifier, modifier: Modifier, actions: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val line = lineColor
    Row(
        modifier = modifier
            .padding(horizontal = 12.dp, vertical = 5.dp)
            .fillMaxWidth()
            .height(116.dp.forText())
            .border(panelLine, line)
            .background(colors.card)
            .then(resume),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(134.dp).fillMaxHeight().background(line, SlantedEnd)) {
            CoverCrop(
                entry,
                Modifier
                    .width(131.dp)
                    .fillMaxHeight()
                    .clip(SlantedEnd)
                    .clickable(onClick = entry.onClickCover),
            )
        }
        Column(
            modifier = Modifier.weight(1f).padding(start = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Title(entry.title, MaterialTheme.typography.titleMedium)
            if (entry.chapter != null) {
                Text(
                    text = entry.chapter,
                    modifier = Modifier
                        .background(colors.ink, SlantedEnd)
                        .padding(start = 8.dp, end = 16.dp, top = 3.dp, bottom = 3.dp),
                    color = colors.onInk,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
            }
            Caption(entry.time)
        }
        Column { actions() }
    }
}

/** A card in the colour of the cover, with a glow behind it. */
@Composable
private fun StageEntry(entry: HistoryEntry, resume: Modifier, modifier: Modifier, actions: @Composable () -> Unit) {
    val colors = stageColors(rememberCoverTone(entry.cover, entry.cover.run { "$mangaId;$url;$lastModified" }))
    Row(
        modifier = modifier
            .padding(horizontal = 12.dp, vertical = 5.dp)
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .stage(
                colors = colors,
                center = {
                    val x = 46.dp.toPx()
                    Offset(if (layoutDirection == LayoutDirection.Ltr) x else size.width - x, size.height / 2)
                },
                radius = { 130.dp.toPx() },
            )
            .then(resume)
            .padding(start = 12.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MangaCover.Book(
            data = entry.cover,
            modifier = Modifier.width(68.dp).shadow(5.dp, CoverShape).background(colors.back),
            shape = CoverShape,
            onClick = entry.onClickCover,
        )
        CompositionLocalProvider(LocalContentColor provides colors.text) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Title(entry.title, MaterialTheme.typography.titleMedium)
                Caption(entry.subtitle)
            }
            Column { actions() }
        }
    }
}

/** The cover stands on a board like the books in the library. */
@Composable
private fun ShelfEntry(entry: HistoryEntry, resume: Modifier, modifier: Modifier, actions: @Composable () -> Unit) {
    val board = MaterialTheme.colorScheme.secondaryContainer
    val shape = MaterialTheme.shapes.extraSmall
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(resume)
            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp)
            .drawBehind {
                val height = 8.dp.toPx()
                drawRoundRect(
                    color = board,
                    topLeft = Offset(-6.dp.toPx(), size.height - height),
                    size = Size(size.width + 12.dp.toPx(), height),
                    cornerRadius = CornerRadius(3.dp.toPx()),
                )
            }
            .padding(start = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        MangaCover.Book(
            data = entry.cover,
            modifier = Modifier.width(74.dp).shadow(4.dp, shape),
            shape = shape,
            onClick = entry.onClickCover,
        )
        Column(Modifier.weight(1f).padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Title(entry.title, MaterialTheme.typography.titleMedium)
            Caption(entry.subtitle)
        }
        Row(Modifier.padding(bottom = 4.dp)) { actions() }
    }
}

/** The cover as a wide poster, with the title big on it. */
@Composable
private fun PosterEntry(entry: HistoryEntry, resume: Modifier, modifier: Modifier, actions: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .fillMaxWidth()
            .height(188.dp.forText())
            .clip(MaterialTheme.shapes.large)
            .background(PanelInk)
            .then(resume),
    ) {
        CoverCrop(entry, Modifier.matchParentSize())
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(0f to Color(0x73111111), 0.3f to Color(0x33111111), 1f to Color(0xF2111111)),
            ),
        )
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MangaCover.Book(
                    data = entry.cover,
                    modifier = Modifier.padding(top = 4.dp).width(44.dp).border(1.5.dp, Color.White, CoverShape),
                    shape = CoverShape,
                    onClick = entry.onClickCover,
                )
                Spacer(Modifier.weight(1f))
                // Dark behind the buttons, for covers that are white there
                Row(Modifier.background(Color(0x99111111), CircleShape)) { actions() }
            }
            Row(
                modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Title(entry.title, MaterialTheme.typography.headlineSmall)
                    Text(entry.subtitle, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                }
                Icon(
                    imageVector = MaterialSymbols.RoundedFilled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(46.dp).background(Color.White, CircleShape).padding(9.dp),
                    tint = PanelInk,
                )
            }
        }
    }
}

/** The day as a line, with a dot for each time. */
@Composable
private fun TimelineEntry(
    entry: HistoryEntry,
    isFirst: Boolean,
    isLast: Boolean,
    resume: Modifier,
    modifier: Modifier,
    actions: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(resume)
            .height(IntrinsicSize.Min)
            .heightIn(min = 64.dp)
            .padding(start = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = entry.time,
            modifier = Modifier.width(66.dp),
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.End,
            maxLines = 1,
        )
        Box(
            Modifier.width(34.dp).fillMaxHeight().drawBehind {
                val middle = center
                drawLine(
                    color = colors.outlineVariant,
                    start = if (isFirst) middle else Offset(middle.x, 0f),
                    end = if (isLast) middle else Offset(middle.x, size.height),
                    strokeWidth = 2.dp.toPx(),
                )
                drawCircle(colors.background, 9.dp.toPx(), middle)
                drawCircle(colors.primary, 5.5.dp.toPx(), middle)
            },
        )
        MangaCover.Book(
            data = entry.cover,
            modifier = Modifier.padding(vertical = 6.dp).width(36.dp),
            onClick = entry.onClickCover,
        )
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Title(entry.title, MaterialTheme.typography.titleSmall)
            entry.chapter?.let { Caption(it) }
        }
        actions()
    }
}

/** A card in the cover's colour on top of others, with the cover sticking out. */
@Composable
private fun DeckEntry(entry: HistoryEntry, resume: Modifier, modifier: Modifier, actions: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f
    val tone = rememberCoverTone(entry.cover, entry.cover.run { "$mangaId;$url;$lastModified" })
    val card = when {
        tone == null -> if (isDark) colors.surfaceContainerHigh else colors.secondaryContainer
        isDark -> tone.color(0.5f, 0.24f)
        else -> tone.color(0.75f, 0.84f)
    }
    val shape = RoundedCornerShape(26.dp)
    Box(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 16.dp)) {
        Row(
            modifier = Modifier
                .padding(top = 16.dp)
                .fillMaxWidth()
                .cardsBelow(card)
                .clip(shape)
                .background(card)
                .then(resume)
                .heightIn(min = 108.dp)
                .padding(start = 114.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Title(entry.title, MaterialTheme.typography.titleLarge)
                Caption(entry.subtitle)
            }
            Column { actions() }
        }
        MangaCover.Book(
            data = entry.cover,
            modifier = Modifier
                .padding(start = 18.dp)
                .width(76.dp)
                .graphicsLayer { rotationZ = -5f }
                .shadow(8.dp, CoverShape),
            shape = CoverShape,
            onClick = entry.onClickCover,
        )
    }
}

/** Glass through which the cover's colours shine. */
@Composable
private fun GlassEntry(entry: HistoryEntry, resume: Modifier, modifier: Modifier, actions: @Composable () -> Unit) {
    val context = LocalContext.current
    Box(modifier.padding(horizontal = 16.dp, vertical = 7.dp).fillMaxWidth()) {
        // So few pixels that they run into each other when they are enlarged, which costs nothing unlike a blur
        val colors = remember(entry.cover) { ImageRequest.Builder(context).data(entry.cover)
                .size(10)
                .precision(Precision.EXACT)
                .memoryCacheKeyExtra("size", "tiny")
                .build() }
        GlassPlate(Modifier.matchParentSize()) {
            AsyncImage(colors, null, Modifier.matchParentSize(), contentScale = ContentScale.FillBounds)
        }
        Row(
            modifier = Modifier.fillMaxWidth().clip(GlassPlateShape).then(resume).padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MangaCover.Book(
                data = entry.cover,
                modifier = Modifier.width(58.dp).shadow(6.dp, GlassCoverShape),
                shape = GlassCoverShape,
                onClick = entry.onClickCover,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Title(entry.title, MaterialTheme.typography.titleMedium)
                Caption(entry.subtitle)
            }
            Row { actions() }
        }
    }
}

/** Books that were put down on top of each other, with their backs to the reader. */
@Composable
private fun LyingEntry(entry: HistoryEntry, resume: Modifier, modifier: Modifier, actions: @Composable () -> Unit) {
    val id = entry.history.mangaId
    val cloth = spineColor(rememberCoverTone(entry.cover, entry.cover.run { "$mangaId;$url;$lastModified" }), id)
    Row(
        modifier = modifier
            // Nobody puts them down exactly above each other
            .padding(start = 12.dp + 5.dp * id.mod(4L).toInt(), end = 12.dp + 5.dp * (id / 4).mod(3L).toInt(), bottom = 2.dp)
            .fillMaxWidth()
            .lyingSpine(cloth)
            .then(resume)
            .padding(start = 26.dp, end = 18.dp, top = 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MangaCover.Book(
            data = entry.cover,
            modifier = Modifier.width(42.dp),
            shape = BookmarkedShape,
            onClick = entry.onClickCover,
        )
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Title(entry.title, MaterialTheme.typography.titleMedium)
                Caption(entry.subtitle)
            }
            Row { actions() }
        }
    }
}

private val BookmarkedShape = RoundedCornerShape(2.dp)

/** Like [spine], for a book that lies down. */
private fun Modifier.lyingSpine(color: Color): Modifier = clip(RoundedCornerShape(3.dp)).drawBehind {
    drawRect(color)
    listOf(11.dp, 15.dp).forEach {
        for (x in listOf(it.toPx(), size.width - it.toPx())) {
            drawLine(Color.White.copy(alpha = 0.28f), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
        }
    }
    drawRect(
        Brush.verticalGradient(
            0f to Color.Black.copy(alpha = 0.22f),
            0.14f to Color.White.copy(alpha = 0.14f),
            0.4f to Color.Transparent,
            1f to Color.Black.copy(alpha = 0.3f),
        ),
    )
}

/** The cover is one tile, the text the other. */
@Composable
private fun TilesEntry(entry: HistoryEntry, resume: Modifier, modifier: Modifier, actions: @Composable () -> Unit) {
    Row(
        modifier = modifier.padding(horizontal = 12.dp, vertical = 4.dp).fillMaxWidth().height(108.dp.forText()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CoverCrop(
            entry,
            Modifier.width(108.dp).fillMaxHeight().clip(TileShape).clickable(onClick = entry.onClickCover),
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(TileShape)
                .background(MaterialTheme.colorScheme.tile)
                .then(resume)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Title(entry.title, MaterialTheme.typography.titleMedium)
                Caption(entry.subtitle)
            }
            Column { actions() }
        }
    }
}

/** The chapter as a big number, like the page in a list of contents. */
@Composable
private fun ContentsEntry(
    entry: HistoryEntry,
    isFirst: Boolean,
    resume: Modifier,
    modifier: Modifier,
    actions: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.headlineMedium
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(resume)
            .then(if (isFirst) Modifier else Modifier.topRule(1.dp, 16.dp))
            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = entry.history.chapterNumber.takeIf { it > -1 }?.let(::formatChapterNumber) ?: "–",
            modifier = Modifier.width(52.dp),
            color = colors.primary,
            autoSize = TextAutoSize.StepBased(12.sp, style.fontSize, 1.sp),
            style = style,
            maxLines = 1,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Title(entry.title, MaterialTheme.typography.titleMedium)
            Caption(entry.subtitle)
        }
        MangaCover.Book(
            data = entry.cover,
            modifier = Modifier.width(44.dp),
            shape = RoundedCornerShape(0.dp),
            onClick = entry.onClickCover,
        )
        Row { actions() }
    }
}

private val CoverShape = RoundedCornerShape(6.dp)
private val GlassCoverShape = RoundedCornerShape(12.dp)

@Composable
private fun CoverCrop(entry: HistoryEntry, modifier: Modifier) = AsyncImage(
    model = entry.cover,
    contentDescription = null,
    modifier = modifier.lostSource(entry.cover),
    alignment = BiasAlignment(0f, -0.4f),
    contentScale = ContentScale.Crop,
)

@Composable
private fun Title(text: String, style: TextStyle) =
    Text(text, style = style, maxLines = 2, overflow = TextOverflow.Ellipsis)

@Composable
private fun Caption(text: String) = Text(
    text = text,
    color = LocalContentColor.current.copy(alpha = 0.75f),
    style = MaterialTheme.typography.bodyMedium,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
)
