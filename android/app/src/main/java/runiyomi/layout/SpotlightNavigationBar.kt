package runiyomi.layout

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import runiyomi.player.isEpisode
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

private val BarHeight = 64.dp
private val BarMargin = 12.dp
private val BarShape = RoundedCornerShape(24.dp)

/** How much of the page the bar covers, which has to stay free at the end of every list. */
internal val spotlightBarSpace: Dp
    @Composable get() = BarHeight + BarMargin * 2 +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

/**
 * Floats over the page, and the chosen tab is marked by a shape that swings over to it. Next to it is the manga to go on
 * with, which is one tap away on every tab.
 */
@Composable
internal fun SpotlightNavigationBar(
    tabs: List<LayoutTab>,
    reading: KeepReading?,
    onContinue: (KeepReading) -> Unit,
    onOpen: (KeepReading) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f
    val edge = Color.White.copy(alpha = if (isDark) 0.16f else 0f)
    val selected = tabs.indexOfFirst { it.isSelected }.coerceAtLeast(0)
    val marked by animateFloatAsState(
        targetValue = selected.toFloat(),
        animationSpec = spring(0.55f, Spring.StiffnessMediumLow),
        label = "marked",
    )
    // Kept while the button goes away
    var shown by remember { mutableStateOf(reading) }
    if (reading != null) shown = reading

    Row(
        modifier = modifier
            .windowInsetsPadding(
                WindowInsets.navigationBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            )
            .padding(horizontal = 14.dp, vertical = BarMargin)
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .height(BarHeight),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .floating(BarShape, isDark) { 0.7f }
                .clip(BarShape)
                .drawBehind {
                    drawRect(colors.surfaceContainer)
                    val tab = size.width / tabs.size
                    val x = (marked + 0.5f) * tab
                    val mark = Size(minOf(tab - 6.dp.toPx(), 92.dp.toPx()), size.height - 12.dp.toPx())
                    drawRoundRect(
                        color = colors.primary,
                        topLeft = Offset(
                            x = (if (layoutDirection == LayoutDirection.Ltr) x else size.width - x) - mark.width / 2,
                            y = (size.height - mark.height) / 2,
                        ),
                        size = mark,
                        cornerRadius = CornerRadius(18.dp.toPx()),
                        alpha = if (isDark) 0.22f else 0.14f,
                    )
                }
                .border(1.dp, edge, BarShape)
                .selectableGroup(),
        ) {
            tabs.forEach { tab ->
                val color = if (tab.isSelected) colors.primary else colors.onSurfaceVariant
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(
                            selected = tab.isSelected,
                            interactionSource = null,
                            indication = null,
                            role = Role.Tab,
                            onClick = tab.onClick,
                        ),
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    TabIcon(tab, color)
                    TabLabel(tab, color, Modifier.padding(horizontal = 3.dp), smallest = 8.sp)
                }
            }
        }

        AnimatedVisibility(
            visible = reading != null,
            enter = expandHorizontally(clip = false) + scaleIn() + fadeIn(),
            exit = shrinkHorizontally(clip = false) + scaleOut() + fadeOut(),
        ) {
            val item = shown ?: return@AnimatedVisibility
            val label = stringResource(
                if (item.chapter.isEpisode) MR.strings.keep_watching else MR.strings.keep_reading,
            ) + ": " + item.manga.title
            Box(
                modifier = Modifier
                    .padding(start = 10.dp)
                    .size(BarHeight)
                    .floating(CircleShape, isDark) { 0.7f }
                    .clip(CircleShape)
                    .background(colors.surfaceContainer)
                    .combinedClickable(role = Role.Button, onClick = { onContinue(item) }, onLongClick = { onOpen(item) })
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = item.manga,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    alignment = BiasAlignment(0f, -0.4f),
                    contentScale = ContentScale.Crop,
                )
                Box(
                    Modifier.fillMaxSize().background(Color(0x59111111)).border(3.dp, colors.primary, CircleShape),
                )
                Icon(
                    imageVector = MaterialSymbols.RoundedFilled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(34.dp),
                    tint = Color.White,
                )
            }
        }
    }
}
