package runiyomi.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import eu.kanade.presentation.manga.components.MangaCover
import runiyomi.extension.lostSource
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/**
 * The top of a manga's page in every layout but Classic.
 *
 * @param info the title, author and source.
 */
@Composable
internal fun LayoutMangaHeader(
    layout: AppLayout,
    manga: Manga,
    appBarPadding: Dp,
    onCoverClick: () -> Unit,
    info: @Composable ColumnScope.(TextStyle, TextAlign?) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    when (layout) {
        AppLayout.CLASSIC, AppLayout.PANELS -> Box {
            WideCover(
                manga = manga,
                onClick = onCoverClick,
                modifier = Modifier
                    .matchParentSize()
                    .padding(bottom = 26.dp)
                    .clip(RisingBottom(44.dp))
                    .scrim(appBarPadding),
            )
            Column {
                Spacer(Modifier.height(appBarPadding + 200.dp))
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    Column(
                        modifier = Modifier
                            .padding(start = 16.dp, end = 56.dp)
                            .widthIn(min = 200.dp)
                            .background(PanelInk)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) { info(typography.headlineSmall, null) }
                }
            }
        }

        AppLayout.SPOTLIGHT -> {
            val stage = stageColors(rememberCoverTone(manga))
            val shape = MaterialTheme.shapes.small
            Column(
                modifier = Modifier
                    .padding(start = 12.dp, end = 12.dp, top = appBarPadding, bottom = 8.dp)
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.extraLarge)
                    .stage(
                        colors = stage,
                        center = { Offset(size.width / 2, 142.dp.toPx()) },
                        radius = { 240.dp.toPx() },
                    )
                    .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                MangaCover.Book(
                    data = ImageRequest.Builder(LocalContext.current).data(manga).crossfade(true).build(),
                    modifier = Modifier.width(160.dp).shadow(10.dp, shape).background(stage.glow, shape),
                    contentDescription = stringResource(MR.strings.manga_cover),
                    shape = shape,
                    onClick = onCoverClick,
                )
                Spacer(Modifier.height(16.dp))
                CompositionLocalProvider(LocalContentColor provides stage.text) {
                    info(typography.headlineSmall, TextAlign.Center)
                }
            }
        }

        AppLayout.SHELF, AppLayout.DECK, AppLayout.GLASS -> Box {
            if (layout != AppLayout.SHELF) {
                WideCover(
                    manga = manga,
                    onClick = null,
                    modifier = Modifier.matchParentSize().clip(RoundedCornerShape(0.dp)).blur(24.dp)
                        .scrim(appBarPadding + 200.dp),
                )
            } else {
                val isDark = colors.background.luminance() < 0.5f
                val backdrop = rememberCoverTone(manga)?.color(0.85f, if (isDark) 0.3f else 0.7f)
                    ?: colors.secondaryContainer
                Box(Modifier.matchParentSize().background(backdrop).scrim(appBarPadding))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(appBarPadding))
                val shape = MaterialTheme.shapes.small
                MangaCover.Book(
                    data = ImageRequest.Builder(LocalContext.current).data(manga).crossfade(true).build(),
                    modifier = Modifier
                        .width(if (layout != AppLayout.SHELF) 190.dp else 150.dp)
                        .shadow(12.dp, shape)
                        .background(MaterialTheme.colorScheme.surfaceVariant, shape),
                    contentDescription = stringResource(MR.strings.manga_cover),
                    shape = shape,
                    onClick = onCoverClick,
                )
                Spacer(Modifier.height(22.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.background, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .padding(start = 20.dp, end = 20.dp, top = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) { info(typography.headlineSmall, TextAlign.Center) }
            }
        }

        AppLayout.POSTER -> Box {
            val top = appBarPadding + 270.dp
            WideCover(
                manga = manga,
                onClick = onCoverClick,
                modifier = Modifier
                    .matchParentSize()
                    .scrim(appBarPadding)
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.72f to colors.background.copy(alpha = 0.82f),
                                1f to colors.background,
                                startY = (top - 170.dp).toPx(),
                                endY = (top + 24.dp).toPx(),
                            ),
                        )
                    },
            )
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Spacer(Modifier.height(top - 24.dp))
                info(typography.headlineLarge, null)
            }
        }

        // A closed book on its board, seen a little from the side
        AppLayout.BOOKCASE -> Column {
            val cover = rememberCoverTone(manga)
            val height = 222.dp
            Spacer(Modifier.height(appBarPadding))
            Box(Modifier.board(height + 4.dp), contentAlignment = Alignment.BottomCenter) {
                Row(Modifier.height(height).shadow(10.dp, MaterialTheme.shapes.extraSmall)) {
                    Box(Modifier.width(24.dp).fillMaxHeight().spine(spineColor(cover, manga.id)))
                    MangaCover.Book(
                        data = ImageRequest.Builder(LocalContext.current).data(manga).crossfade(true).build(),
                        modifier = Modifier.width(height * MangaCover.Book.ratio).background(colors.surfaceVariant),
                        contentDescription = stringResource(MR.strings.manga_cover),
                        shape = RoundedCornerShape(0.dp),
                        onClick = onCoverClick,
                    )
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) { info(typography.headlineSmall, TextAlign.Center) }
        }

        AppLayout.MOSAIC -> Box(Modifier.padding(start = 12.dp, end = 12.dp, top = appBarPadding, bottom = 4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(Modifier.weight(COVER_PART))
                Column(
                    modifier = Modifier
                        .weight(1f - COVER_PART)
                        .heightIn(min = 226.dp)
                        .clip(TileShape)
                        .background(colors.tile)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.Bottom),
                ) { info(typography.titleLarge, null) }
            }
            // As high as the text needs it
            Row(Modifier.matchParentSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WideCover(
                    manga = manga,
                    onClick = onCoverClick,
                    modifier = Modifier.weight(COVER_PART).fillMaxHeight().clip(TileShape),
                )
                Spacer(Modifier.weight(1f - COVER_PART))
            }
        }

        // The title lies on a corner of the picture
        AppLayout.MAGAZINE -> Box {
            WideCover(
                manga = manga,
                onClick = onCoverClick,
                modifier = Modifier.fillMaxWidth().height(appBarPadding + 240.dp).scrim(appBarPadding),
            )
            Column(
                modifier = Modifier
                    .padding(top = appBarPadding + 186.dp, end = 44.dp)
                    .fillMaxWidth()
                    .background(colors.background)
                    .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) { info(typography.headlineLarge, null) }
        }

        AppLayout.INDEX -> Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = appBarPadding + 8.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                info(typography.headlineMedium, null)
            }
            MangaCover.Book(
                data = ImageRequest.Builder(LocalContext.current).data(manga).crossfade(true).build(),
                modifier = Modifier.width(84.dp),
                contentDescription = stringResource(MR.strings.manga_cover),
                onClick = onCoverClick,
            )
        }
    }
}

/** Of the width, next to the tile with the text. */
private const val COVER_PART = 0.42f

@Composable
private fun WideCover(manga: Manga, onClick: (() -> Unit)?, modifier: Modifier) {
    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current).data(manga).crossfade(true).build(),
        contentDescription = if (onClick != null) stringResource(MR.strings.manga_cover) else null,
        modifier = modifier
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .lostSource(manga, hasSign = false),
        // Faces are rather in the upper part of a cover
        alignment = BiasAlignment(0f, -0.6f),
        contentScale = ContentScale.Crop,
    )
}

/** Keeps the clock and the battery readable on any cover. */
@Composable
private fun Modifier.scrim(height: Dp): Modifier {
    val color = MaterialTheme.colorScheme.background
    return drawWithContent {
        drawContent()
        drawRect(
            Brush.verticalGradient(listOf(color.copy(alpha = 0.7f), color.copy(alpha = 0f)), endY = height.toPx()),
            size = size.copy(height = height.toPx().coerceAtMost(size.height)),
        )
    }
}

/** Behind the buttons on top of a cover, as long as the bar they are in is see-through. */
@Composable
internal fun Modifier.onCover(layout: AppLayout, visibility: () -> Float): Modifier {
    val colors = MaterialTheme.colorScheme
    val line = lineColor
    return when (layout) {
        AppLayout.CLASSIC, AppLayout.INDEX -> this
        AppLayout.PANELS -> padding(horizontal = 2.dp).drawBehind {
            val alpha = visibility()
            val inset = 3.dp.toPx()
            val area = Rect(Offset.Zero, size).deflate(inset)
            drawRect(line, area.topLeft, area.size, alpha)
            val inner = area.deflate(panelLine.toPx())
            drawRect(colors.background, inner.topLeft, inner.size, alpha)
        }
        AppLayout.BOOKCASE, AppLayout.MOSAIC, AppLayout.MAGAZINE -> {
            val corner = when (layout) {
                AppLayout.BOOKCASE -> 4.dp
                AppLayout.MOSAIC -> 12.dp
                else -> 0.dp
            }
            padding(horizontal = 2.dp).drawBehind {
                val area = Rect(Offset.Zero, size).deflate(3.dp.toPx())
                drawRoundRect(colors.background, area.topLeft, area.size, CornerRadius(corner.toPx()), alpha = 0.9f * visibility())
            }
        }
        else -> padding(horizontal = 2.dp).drawBehind {
            drawCircle(colors.background, size.minDimension / 2 - 3.dp.toPx(), alpha = 0.8f * visibility())
        }
    }
}

/** Around the buttons for the library, trackers and so on. */
@Composable
internal fun Modifier.actionRow(layout: AppLayout): Modifier = when (layout) {
    AppLayout.PANELS -> border(panelLine, lineColor).padding(panelLine)
    AppLayout.SPOTLIGHT, AppLayout.SHELF, AppLayout.DECK, AppLayout.GLASS ->
        background(MaterialTheme.colorScheme.card, MaterialTheme.shapes.large).padding(4.dp)
    AppLayout.MOSAIC -> background(MaterialTheme.colorScheme.tile, TileShape).padding(4.dp)
    AppLayout.MAGAZINE -> topRule(1.dp).padding(vertical = 4.dp)
    else -> this
}
