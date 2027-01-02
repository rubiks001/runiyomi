package runiyomi.layout

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal class LayoutTab(
    val title: String,
    val icon: Painter,
    val isSelected: Boolean,
    val onClick: () -> Unit,
    val badge: (@Composable () -> Unit)?,
)

/** The bar at the bottom in every layout but Classic, which has Material's, and those where it floats. */
@Composable
internal fun LayoutNavigationBar(layout: AppLayout, tabs: List<LayoutTab>) {
    val colors = MaterialTheme.colorScheme
    val line = lineColor
    val bar = Modifier.fillMaxWidth().background(colors.background)
    when (layout) {
        AppLayout.CLASSIC, AppLayout.SPOTLIGHT, AppLayout.GLASS, AppLayout.MOSAIC, AppLayout.PANELS -> TabRow(
            modifier = bar
                .drawBehind { drawRect(line, size = size.copy(height = panelLine.toPx())) }
                .windowInsetsPadding(NavigationBarDefaults.windowInsets)
                .padding(horizontal = 4.dp, vertical = 8.dp)
                .height(60.dp),
            tabs = tabs,
        ) { tab ->
            val color = if (tab.isSelected) colors.onInk else colors.onBackground
            TabColumn(
                tab = tab,
                color = color,
                modifier = Modifier
                    .clip(Slanted)
                    .background(if (tab.isSelected) colors.ink else Color.Transparent),
                // In the middle of the slanted shape at this height, and clear of its edges
                labelMargin = PaddingValues(start = 4.dp, end = 13.dp),
            )
        }

        AppLayout.SHELF -> TabRow(
            modifier = bar
                .windowInsetsPadding(NavigationBarDefaults.windowInsets)
                .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp)
                .shadow(6.dp, MaterialTheme.shapes.large)
                .background(colors.card)
                .height(64.dp),
            tabs = tabs,
        ) { tab -> TabColumn(tab, if (tab.isSelected) colors.primary else colors.onSurfaceVariant) }

        AppLayout.POSTER -> Row(
            modifier = bar
                .windowInsetsPadding(NavigationBarDefaults.windowInsets)
                .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp)
                .clip(CircleShape)
                .background(colors.surfaceContainer)
                .padding(6.dp)
                .height(48.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // A small phone has just enough room for the five icons
            val side = if (LocalConfiguration.current.screenWidthDp < 360) 10.dp else 14.dp
            tabs.forEach { tab ->
                val color = if (tab.isSelected) colors.onPrimaryContainer else colors.onSurface
                Row(
                    modifier = Modifier
                        // Its word gets what the others leave, or a long one would push the last tab out
                        .then(if (tab.isSelected) Modifier.weight(1f, fill = false) else Modifier)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(if (tab.isSelected) colors.primaryContainer else Color.Transparent)
                        .tab(tab)
                        .padding(horizontal = side),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TabIcon(tab, color)
                    AnimatedVisibility(tab.isSelected) { TabLabel(tab, color, Modifier.padding(start = 8.dp)) }
                }
            }
        }

        AppLayout.INDEX -> TabRow(
            modifier = bar
                .drawBehind { drawRect(colors.outlineVariant, size = size.copy(height = 1.dp.toPx())) }
                .windowInsetsPadding(NavigationBarDefaults.windowInsets)
                .height(52.dp),
            tabs = tabs,
        ) { tab ->
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth()
                    .drawBehind {
                        if (tab.isSelected) drawRect(colors.primary, size = size.copy(height = 4.dp.toPx()))
                    },
                contentAlignment = Alignment.Center,
            ) {
                BadgedBox(badge = { tab.badge?.invoke() }) {
                    TabLabel(tab, if (tab.isSelected) colors.onBackground else colors.onSurfaceVariant)
                }
            }
        }

        AppLayout.DECK -> TabRow(
            modifier = bar.windowInsetsPadding(NavigationBarDefaults.windowInsets).height(56.dp),
            tabs = tabs,
        ) { tab ->
            Column(
                modifier = Modifier.fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TabIcon(tab, if (tab.isSelected) colors.primary else colors.onSurfaceVariant)
                Box(
                    Modifier
                        .width(18.dp)
                        .height(4.dp)
                        .background(if (tab.isSelected) colors.primary else Color.Transparent, CircleShape),
                )
            }
        }

        // A bookmark hangs out of the open page
        AppLayout.BOOKCASE -> TabRow(
            modifier = bar
                .drawBehind { drawRect(colors.outlineVariant, size = size.copy(height = 1.dp.toPx())) }
                .windowInsetsPadding(NavigationBarDefaults.windowInsets)
                .height(64.dp),
            tabs = tabs,
        ) { tab ->
            TabColumn(
                tab = tab,
                color = if (tab.isSelected) colors.primary else colors.onSurfaceVariant,
                modifier = Modifier.drawBehind { if (tab.isSelected) bookmark(colors.primary) },
            )
        }

        AppLayout.MAGAZINE -> TabRow(
            modifier = bar
                .drawBehind { drawRect(line, size = size.copy(height = headRule.toPx())) }
                .windowInsetsPadding(NavigationBarDefaults.windowInsets)
                .padding(start = 8.dp, end = 8.dp, top = headRule)
                .height(54.dp),
            tabs = tabs,
        ) { tab ->
            Box {
                TabLabel(
                    tab = tab,
                    color = if (tab.isSelected) colors.onBackground else colors.onSurfaceVariant,
                    modifier = Modifier
                        .underlined(if (tab.isSelected) colors.primary else Color.Transparent, bottom = 0.dp)
                        .padding(bottom = 9.dp),
                )
                // Above the word, which has no icon to put it on
                Box(Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-13).dp)) { tab.badge?.invoke() }
            }
        }
    }
}

/** From the upper edge, next to the icon. */
private fun DrawScope.bookmark(color: Color) {
    val width = 12.dp.toPx()
    val height = 20.dp.toPx()
    val side = if (layoutDirection == LayoutDirection.Ltr) 1 else -1
    val x = size.width / 2 + side * 22.dp.toPx() - width / 2
    val path = Path().apply {
        moveTo(x, 0f)
        lineTo(x + width, 0f)
        lineTo(x + width, height)
        lineTo(x + width / 2, height - 5.dp.toPx())
        lineTo(x, height)
        close()
    }
    drawPath(path, color)
}

@Composable
private fun TabRow(
    tabs: List<LayoutTab>,
    modifier: Modifier,
    content: @Composable RowScope.(LayoutTab) -> Unit,
) {
    Row(modifier.selectableGroup()) {
        tabs.forEach { tab ->
            Box(
                modifier = Modifier.weight(1f).fillMaxHeight().tab(tab),
                contentAlignment = Alignment.Center,
            ) { this@Row.content(tab) }
        }
    }
}

private fun Modifier.tab(tab: LayoutTab) =
    selectable(selected = tab.isSelected, role = Role.Tab, onClick = tab.onClick)

@Composable
private fun TabColumn(
    tab: LayoutTab,
    color: Color,
    modifier: Modifier = Modifier,
    labelMargin: PaddingValues = PaddingValues(horizontal = 3.dp),
) {
    Column(
        modifier = modifier.fillMaxWidth().fillMaxHeight(),
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TabIcon(tab, color)
        TabLabel(tab, color, Modifier.padding(labelMargin))
    }
}

@Composable
internal fun TabIcon(tab: LayoutTab, color: Color) {
    BadgedBox(badge = { tab.badge?.invoke() }) {
        Icon(tab.icon, contentDescription = tab.title, modifier = Modifier.size(24.dp), tint = color)
    }
}

@Composable
internal fun TabLabel(tab: LayoutTab, color: Color, modifier: Modifier = Modifier, smallest: TextUnit = 9.sp) {
    Text(
        text = tab.title,
        modifier = modifier,
        color = color,
        autoSize = tabLabelSize(MaterialTheme.typography.labelMedium, smallest),
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Long words, as in French and Russian, get a little smaller before they are cut off. */
fun tabLabelSize(style: TextStyle, smallest: TextUnit = 9.sp) =
    TextAutoSize.StepBased(minFontSize = smallest, maxFontSize = style.fontSize, stepSize = 0.5.sp)
