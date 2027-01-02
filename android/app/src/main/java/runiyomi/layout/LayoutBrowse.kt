package runiyomi.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.browse.components.SourceIcon
import tachiyomi.domain.source.model.Source
import tachiyomi.presentation.core.components.material.TabText
import tachiyomi.presentation.core.util.secondaryItemAlpha
import kotlin.math.absoluteValue

/** How many sources are next to each other. With one they are rows, which look like those of [browseRow]. */
internal val AppLayout.sourcesPerRow: Int
    get() = when (this) {
        AppLayout.CLASSIC, AppLayout.INDEX, AppLayout.DECK, AppLayout.BOOKCASE, AppLayout.MAGAZINE -> 1
        AppLayout.SPOTLIGHT, AppLayout.PANELS, AppLayout.POSTER, AppLayout.GLASS, AppLayout.MOSAIC -> 2
        AppLayout.SHELF -> 3
    }

/** The frame of a source or an extension in a list. */
@Composable
internal fun Modifier.browseRow(layout: AppLayout): Modifier {
    val colors = MaterialTheme.colorScheme
    return when (layout) {
        AppLayout.CLASSIC -> this
        AppLayout.PANELS -> padding(horizontal = 12.dp, vertical = 4.dp).border(panelLine, lineColor)
            .background(colors.card)
        AppLayout.SPOTLIGHT -> padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp))
            .background(colors.surfaceContainer)
        AppLayout.SHELF -> padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp))
            .background(colors.card)
        AppLayout.POSTER -> padding(horizontal = 12.dp, vertical = 4.dp).clip(MaterialTheme.shapes.large)
            .background(colors.surfaceContainerHigh)
        AppLayout.INDEX, AppLayout.BOOKCASE, AppLayout.MOSAIC, AppLayout.MAGAZINE -> listRow(layout, isFirst = false, isLast = false)
        AppLayout.DECK -> padding(
            start = 16.dp,
            end = 16.dp,
            top = 4.dp,
            bottom = 14.dp,
        ).cardsBelow(colors.secondaryContainer)
            .clip(RoundedCornerShape(26.dp)).background(colors.card)
            .border(1.dp, colors.outlineVariant, RoundedCornerShape(26.dp))
        AppLayout.GLASS -> {
            val isDark = colors.background.luminance() < 0.5f
            padding(horizontal = 16.dp, vertical = 6.dp).floating(GlassPlateShape, isDark) { 0.3f }
                .clip(GlassPlateShape).background(colors.card).background(glassSheen(isDark))
                .border(1.dp, glassEdge(isDark), GlassPlateShape)
        }
    }
}

/** Sources next to each other, for layouts with more than one [sourcesPerRow]. */
@Composable
internal fun SourceTiles(
    layout: AppLayout,
    sources: List<Source>,
    language: @Composable (Source) -> String,
    onClick: (Source) -> Unit,
    onLongClick: (Source) -> Unit,
    latest: @Composable (Source) -> Unit,
    pin: @Composable (Source) -> Unit,
    modifier: Modifier = Modifier,
) {
    val board = MaterialTheme.colorScheme.secondaryContainer
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (layout == AppLayout.SHELF) {
                    Modifier.drawBehind {
                        // Below the icons, which are 64 high
                        drawRoundRect(
                            color = board,
                            topLeft = Offset(8.dp.toPx(), 78.dp.toPx()),
                            size = Size(size.width - 16.dp.toPx(), 8.dp.toPx()),
                            cornerRadius = CornerRadius(3.dp.toPx()),
                        )
                    }
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 12.dp, vertical = if (layout == AppLayout.SHELF) 0.dp else 5.dp),
        horizontalArrangement = Arrangement.spacedBy(if (layout == AppLayout.SHELF) 0.dp else 10.dp),
    ) {
        sources.forEach { source ->
            val tap = Modifier.combinedClickable(onClick = { onClick(source) }, onLongClick = { onLongClick(source) })
            val tile = Tile(source, language(source), tap, { latest(source) }, { pin(source) })
            when (layout) {
                AppLayout.SPOTLIGHT -> StageTile(tile)
                AppLayout.SHELF -> ShelfTile(tile)
                AppLayout.POSTER -> PosterTile(tile)
                AppLayout.GLASS -> GlassTile(tile)
                AppLayout.MOSAIC -> PlainTile(tile)
                else -> PanelTile(tile)
            }
        }
        repeat(layout.sourcesPerRow - sources.size) { Spacer(Modifier.weight(1f)) }
    }
}

private class Tile(
    val source: Source,
    val language: String,
    val tap: Modifier,
    val latest: @Composable () -> Unit,
    val pin: @Composable () -> Unit,
)

/** A panel with the icon in a box of ink. */
@Composable
private fun RowScope.PanelTile(tile: Tile) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.weight(1f).border(panelLine, lineColor).background(colors.card).then(tile.tap).padding(panelLine),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.background(
                    colors.ink,
                    SlantedEnd,
                ).padding(start = 12.dp, end = 26.dp, top = 9.dp, bottom = 9.dp),
            ) {
                SourceIcon(tile.source, Modifier.size(44.dp))
            }
            Spacer(Modifier.weight(1f))
            tile.pin()
        }
        TileTexts(tile, Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp))
        Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) { tile.latest() }
    }
}

/** The icon with a glow behind it. */
@Composable
private fun RowScope.StageTile(tile: Tile) {
    val colors = stageColors()
    Box(
        modifier = Modifier
            .weight(1f)
            .clip(MaterialTheme.shapes.large)
            .stage(
                colors = colors,
                center = { Offset(size.width / 2, 54.dp.toPx()) },
                radius = { 100.dp.toPx() },
            )
            .then(tile.tap),
    ) {
        CompositionLocalProvider(LocalContentColor provides colors.text) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                SourceIcon(tile.source, Modifier.padding(top = 26.dp).size(56.dp))
                TileTexts(tile, Modifier.padding(start = 12.dp, end = 12.dp, top = 14.dp), TextAlign.Center)
                Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                    WithPrimary(colors.accent, tile.latest)
                }
            }
            Box(Modifier.align(Alignment.TopEnd)) { WithPrimary(colors.accent, tile.pin) }
        }
    }
}

/** An icon standing on a board. */
@Composable
private fun RowScope.ShelfTile(tile: Tile) {
    Box(Modifier.weight(1f)) {
        Column(
            modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).then(tile.tap).padding(top = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 4.dp, bottomEnd = 4.dp)
            Box(
                Modifier.size(64.dp).shadow(4.dp, shape).background(MaterialTheme.colorScheme.card),
                contentAlignment = Alignment.Center,
            ) { SourceIcon(tile.source, Modifier.size(48.dp)) }
            TileTexts(tile, Modifier.padding(start = 6.dp, end = 6.dp, top = 14.dp), TextAlign.Center)
            Box(Modifier.heightIn(min = 48.dp)) { tile.latest() }
        }
        Box(Modifier.align(Alignment.TopEnd)) { tile.pin() }
    }
}

/** The icon again behind it, so big that only its colours are left. */
@Composable
private fun RowScope.PosterTile(tile: Tile) {
    Box(
        modifier = Modifier
            .weight(1f)
            .clip(MaterialTheme.shapes.large)
            .background(PanelInk)
            .then(tile.tap),
    ) {
        HugeIcon(tile.source)
        Box(
            Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color(0x66111111), Color(0xE6111111)))),
        )
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Column {
                Row(Modifier.padding(start = 14.dp, top = 6.dp)) {
                    SourceIcon(tile.source, Modifier.padding(top = 8.dp).size(52.dp))
                    Spacer(Modifier.weight(1f))
                    WithPrimary(Color.White, tile.pin)
                }
                Spacer(Modifier.height(16.dp))
                TileTexts(tile, Modifier.padding(horizontal = 14.dp))
                Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                    WithPrimary(Color(0xFFCDB8FF), tile.latest)
                }
            }
        }
    }
}

/** Glass in the icon's colours. */
@Composable
private fun RowScope.GlassTile(tile: Tile) {
    Box(Modifier.weight(1f).padding(bottom = 4.dp)) {
        GlassPlate(Modifier.matchParentSize()) { HugeIcon(tile.source) }
        Column(Modifier.clip(GlassPlateShape).then(tile.tap)) {
            Row(Modifier.padding(start = 14.dp, top = 6.dp, end = 4.dp)) {
                SourceIcon(tile.source, Modifier.padding(top = 8.dp).size(48.dp))
                Spacer(Modifier.weight(1f))
                tile.pin()
            }
            TileTexts(tile, Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp))
            Box(Modifier.heightIn(min = 48.dp).padding(start = 2.dp), contentAlignment = Alignment.CenterStart) {
                tile.latest()
            }
        }
    }
}

@Composable
private fun RowScope.PlainTile(tile: Tile) {
    Column(Modifier.weight(1f).clip(TileShape).background(MaterialTheme.colorScheme.tile).then(tile.tap)) {
        Row(Modifier.padding(start = 14.dp, top = 6.dp, end = 4.dp)) {
            SourceIcon(tile.source, Modifier.padding(top = 8.dp).size(44.dp).clip(ChipShape))
            Spacer(Modifier.weight(1f))
            tile.pin()
        }
        TileTexts(tile, Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp))
        Box(Modifier.heightIn(min = 48.dp).padding(start = 2.dp), contentAlignment = Alignment.CenterStart) { tile.latest() }
    }
}

@Composable
private fun BoxScope.HugeIcon(source: Source) {
    Box(Modifier.matchParentSize().clipToBounds(), contentAlignment = Alignment.Center) {
        SourceIcon(
            source,
            Modifier.size(48.dp).graphicsLayer {
                scaleX = 12f
                scaleY = 12f
                rotationZ = -14f
            },
        )
    }
}

@Composable
private fun WithPrimary(color: Color, content: @Composable () -> Unit) {
    MaterialTheme(MaterialTheme.colorScheme.copy(primary = color, onBackground = color), content = content)
}

@Composable
private fun TileTexts(tile: Tile, modifier: Modifier, align: TextAlign = TextAlign.Start) {
    Column(modifier.fillMaxWidth()) {
        Text(
            text = tile.source.name,
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.titleMedium,
            textAlign = align,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = tile.language,
            modifier = Modifier.fillMaxWidth().secondaryItemAlpha(),
            style = MaterialTheme.typography.bodySmall,
            textAlign = align,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The name of a group of sources or extensions. */
@Composable
internal fun BrowseHeader(
    layout: AppLayout,
    text: String,
    modifier: Modifier = Modifier,
    action: @Composable RowScope.() -> Unit = {},
) {
    if (layout == AppLayout.MAGAZINE) {
        Row(
            modifier = modifier
                .padding(start = 16.dp, end = 16.dp, top = 18.dp)
                .topRule(headRule)
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
            action()
        }
        return
    }
    Row(modifier.fillMaxWidth().padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        DayHeader(layout, text, Modifier)
        Spacer(Modifier.weight(1f))
        action()
    }
}

/**
 * The tabs at the top of a page. What marks the open one moves along with the finger.
 *
 * @param tabs their names and how many new things each has.
 */
@Composable
internal fun LayoutTabs(layout: AppLayout, tabs: List<Pair<String, Int?>>, state: PagerState, onClick: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f
    val isPanels = layout == AppLayout.PANELS
    val shape: Shape = when (layout) {
        AppLayout.PANELS -> Slanted
        AppLayout.MOSAIC -> ChipShape
        // A book on the board, and a line below the words
        AppLayout.BOOKCASE -> RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)
        AppLayout.MAGAZINE -> RoundedCornerShape(0.dp)
        else -> CircleShape
    }
    val isMagazine = layout == AppLayout.MAGAZINE
    val marker = when {
        isPanels || layout == AppLayout.MOSAIC -> colors.ink
        layout == AppLayout.POSTER -> colors.onBackground
        else -> colors.primaryContainer
    }
    val onMarker = when {
        isPanels || layout == AppLayout.MOSAIC -> colors.onInk
        isMagazine -> colors.onBackground
        layout == AppLayout.POSTER -> colors.background
        else -> colors.onPrimaryContainer
    }
    val track = when (layout) {
        AppLayout.GLASS -> Modifier.floating(CircleShape, isDark) { 0.3f }.background(colors.card, CircleShape)
            .background(glassSheen(isDark), CircleShape).border(1.dp, glassEdge(isDark), CircleShape)
        AppLayout.PANELS -> Modifier.border(panelLine, lineColor).background(colors.card)
        AppLayout.POSTER, AppLayout.MAGAZINE -> Modifier
        AppLayout.MOSAIC -> Modifier.background(colors.tile, MaterialTheme.shapes.medium)
        AppLayout.BOOKCASE -> Modifier.drawBehind {
            val thick = 6.dp.toPx()
            drawRect(colors.secondaryContainer, Offset(0f, size.height - thick), size.copy(height = thick))
        }
        else -> Modifier.background(colors.card, CircleShape)
    }
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp)
            .then(track)
            .padding(
                when (layout) {
                    AppLayout.PANELS -> PaddingValues(panelLine)
                    AppLayout.BOOKCASE -> PaddingValues(start = 8.dp, end = 8.dp, bottom = 6.dp)
                    else -> PaddingValues(4.dp)
                },
            )
            .drawBehind {
                val tab = Size(size.width / tabs.size, size.height)
                val at = (state.currentPage + state.currentPageOffsetFraction) * tab.width
                translate(left = if (isLtr) at else size.width - tab.width - at) {
                    if (isMagazine) {
                        val thick = 4.dp.toPx()
                        drawRect(colors.primary, Offset(tab.width * 0.2f, tab.height - thick), Size(tab.width * 0.6f, thick))
                    } else {
                        drawOutline(shape.createOutline(tab, layoutDirection, this), marker)
                    }
                }
            }
            .selectableGroup(),
    ) {
        tabs.forEachIndexed { index, (name, count) ->
            val cover = (1f - (state.currentPage + state.currentPageOffsetFraction - index).absoluteValue).coerceIn(
                0f,
                1f,
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(shape)
                    .selectable(
                        selected = state.currentPage == index,
                        role = Role.Tab,
                        onClick = { onClick(index) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                CompositionLocalProvider(LocalContentColor provides lerp(colors.onSurface, onMarker, cover)) {
                    ProvideTextStyle(MaterialTheme.typography.titleSmall) { TabText(text = name, badgeCount = count) }
                }
            }
        }
    }
}

/** The edges of two more cards that seem to lie below this one. */
internal fun Modifier.cardsBelow(color: Color) = drawBehind {
    val corner = CornerRadius(26.dp.toPx())
    for (card in 2 downTo 1) {
        val inset = card * 12.dp.toPx()
        drawRoundRect(
            color = color.copy(alpha = if (card == 1) 0.6f else 0.32f),
            topLeft = Offset(inset, card * 6.dp.toPx()),
            size = Size(size.width - inset * 2, size.height),
            cornerRadius = corner,
        )
    }
}
