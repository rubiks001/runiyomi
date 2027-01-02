package runiyomi.layout

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tachiyomi.presentation.core.components.material.TabText

internal val ChipShape = RoundedCornerShape(12.dp)

/** The names of the categories above the library, for layouts with tabs of their own. */
internal val AppLayout.hasOwnCategoryTabs get() = this == AppLayout.MOSAIC || this == AppLayout.MAGAZINE

/** @param tabs their names, and how much is in each if the user wants to see that. */
@Composable
internal fun CategoryTabs(layout: AppLayout, tabs: List<Pair<String, Int?>>, selected: Int, onClick: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val isMagazine = layout == AppLayout.MAGAZINE
    val state = rememberLazyListState()
    LaunchedEffect(selected) { state.animateScrollToItem((selected - 1).coerceAtLeast(0)) }
    LazyRow(
        state = state,
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        contentPadding = PaddingValues(horizontal = if (isMagazine) 20.dp else 12.dp),
        horizontalArrangement = Arrangement.spacedBy(if (isMagazine) 20.dp else 8.dp),
    ) {
        itemsIndexed(tabs) { index, (name, count) ->
            val isSelected = index == selected
            val tap = Modifier.selectable(selected = isSelected, role = Role.Tab, onClick = { onClick(index) })
            val back by animateColorAsState(if (isSelected) colors.ink else colors.tile, label = "tab")
            val color = when {
                isMagazine -> if (isSelected) colors.onBackground else colors.onSurfaceVariant
                isSelected -> colors.onInk
                else -> colors.onSurface
            }
            Box(
                modifier = if (isMagazine) {
                    tap.heightIn(min = 48.dp).underlined(if (isSelected) colors.primary else Color.Transparent, bottom = 8.dp)
                } else {
                    Modifier
                        .padding(vertical = 4.dp)
                        .clip(ChipShape)
                        .background(back)
                        .then(tap)
                        .heightIn(min = 40.dp)
                        .padding(horizontal = 16.dp)
                },
                contentAlignment = Alignment.Center,
            ) {
                CompositionLocalProvider(LocalContentColor provides color) {
                    ProvideTextStyle(MaterialTheme.typography.titleSmall) { TabText(name, count, color) }
                }
            }
        }
    }
}

/** A bar below the words, as wide as they are. */
internal fun Modifier.underlined(color: Color, bottom: Dp) = drawBehind {
    val thick = 4.dp.toPx()
    drawRect(color, Offset(0f, size.height - bottom.toPx() - thick), Size(size.width, thick))
}

private val TileBarHeight = 58.dp
private val TileBarMargin = 10.dp

/** How much of the page the tiles at the bottom cover. */
internal val mosaicBarSpace: Dp
    @Composable get() = TileBarHeight + TileBarMargin * 2 +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

/** A tile for every tab, floating over the page. The open one is wider and has its name on it. */
@Composable
internal fun MosaicNavigationBar(tabs: List<LayoutTab>) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .windowInsetsPadding(
                WindowInsets.navigationBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            )
            .padding(horizontal = 12.dp, vertical = TileBarMargin)
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .height(TileBarHeight)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tabs.forEach { tab ->
            val weight by animateFloatAsState(
                targetValue = if (tab.isSelected) 2.1f else 1f,
                animationSpec = spring(0.7f, Spring.StiffnessMediumLow),
                label = "tile",
            )
            val back by animateColorAsState(if (tab.isSelected) colors.ink else colors.tile, label = "back")
            val color = if (tab.isSelected) colors.onInk else colors.onSurface
            Row(
                modifier = Modifier
                    .weight(weight)
                    .fillMaxHeight()
                    .floating(shape, isDark) { 0.25f }
                    .background(back, shape)
                    .clip(shape)
                    .selectable(selected = tab.isSelected, role = Role.Tab, onClick = tab.onClick)
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TabIcon(tab, color)
                if (tab.isSelected) TabLabel(tab, color, Modifier.weight(1f, fill = false))
            }
        }
    }
}
