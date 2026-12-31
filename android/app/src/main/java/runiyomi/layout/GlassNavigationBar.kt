package runiyomi.layout

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.absoluteValue

private val BarHeight = 66.dp
private val BarMargin = 14.dp
private const val SHADOW_STEPS = 8

/** How much of the page the bar covers, which has to stay free at the end of every list. */
internal val glassBarSpace: Dp
    @Composable get() = BarHeight + BarMargin * 2 +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

/**
 * Floats over the page. A lens shows the chosen tab, and can also be dragged to another one.
 *
 * Under a finger the bar rises, light follows the finger and the lens swells out of the bar.
 */
@Composable
internal fun GlassNavigationBar(tabs: List<LayoutTab>, backdrop: Backdrop, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val currentTabs by rememberUpdatedState(tabs)
    val selected = tabs.indexOfFirst { it.isSelected }.coerceAtLeast(0)
    val isDark = colors.background.luminance() < 0.5f

    var isHeld by remember { mutableStateOf(false) }
    var finger by remember { mutableFloatStateOf(0f) }
    val held = animateFloatAsState(if (isHeld) 1f else 0f, spring(0.5f, Spring.StiffnessMediumLow), label = "held")

    BoxWithConstraints(
        modifier = modifier
            .windowInsetsPadding(
                WindowInsets.navigationBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            )
            .padding(horizontal = 16.dp, vertical = BarMargin)
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .height(BarHeight)
            .pointerInput(Unit) {
                awaitEachGesture {
                    // Only watches, so the tabs still get every touch
                    finger = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position.x
                    isHeld = true
                    try {
                        do {
                            val changes = awaitPointerEvent(PointerEventPass.Initial).changes
                            finger = changes.first().position.x
                        } while (changes.any { it.pressed })
                    } finally {
                        isHeld = false
                    }
                }
            }
            .graphicsLayer {
                scaleX = 1f + 0.02f * held.value
                scaleY = 1f + 0.05f * held.value
                translationY = -3.dp.toPx() * held.value
            }
            .floating(CircleShape, isDark) { 1f + 0.9f * held.value }
            .glass(backdrop, CircleShape, colors.card.copy(alpha = 0.5f), colors.background),
    ) {
        // Where the lens is, in tabs from the left. Null unless it is dragged
        var dragged by remember { mutableStateOf<Float?>(null) }
        val last = tabs.lastIndex
        val place = { index: Int -> if (isLtr) index else last - index }
        val target = dragged ?: place(selected).toFloat()
        // The side in front is faster, so the lens stretches like a drop on its way
        val fast = animateFloatAsState(target, spring(0.8f, Spring.StiffnessMediumLow * 2.2f), label = "front")
        val slow = animateFloatAsState(target, spring(0.72f, Spring.StiffnessLow * 1.6f), label = "back")
        val lensFill = colors.primaryContainer.copy(alpha = 0.92f)

        Box(
            Modifier.fillMaxSize().clip(CircleShape).drawBehind {
                val light = held.value.coerceIn(0f, 1f)
                if (light < 0.01f) return@drawBehind
                val glow = Brush.radialGradient(
                    listOf(Color.White.copy(alpha = if (isDark) 0.28f else 0.85f), Color.Transparent),
                    center = Offset(finger, size.height / 2),
                    radius = 110.dp.toPx(),
                )
                drawRect(glow, alpha = light)
            },
        )
        Box(
            Modifier.fillMaxSize().padding(5.dp).drawBehind {
                val swell = held.value * 6.dp.toPx()
                val tab = size.width / tabs.size
                val left = minOf(fast.value, slow.value) * tab
                val right = maxOf(fast.value, slow.value) * tab + tab
                val squash = ((right - left - tab) / tab).coerceIn(0f, 1f) * 5.dp.toPx()
                val corner = CornerRadius(size.height / 2 + swell)
                val at = Offset(left - swell * 0.7f, squash - swell)
                val lens = Size(right - left + swell * 1.4f, size.height - squash * 2 + swell * 2)
                // Its own shadow, which falls further while it is out of the bar
                val fall = (2.dp + 4.dp * held.value).toPx()
                for (step in 1..SHADOW_STEPS) {
                    val spread = (step - SHADOW_STEPS / 2f) * 1.1.dp.toPx()
                    drawRoundRect(
                        color = Color.Black.copy(alpha = if (isDark) 0.075f else 0.035f),
                        topLeft = Offset(at.x - spread, at.y - spread + fall),
                        size = Size(lens.width + spread * 2, lens.height + spread * 2),
                        cornerRadius = CornerRadius(lens.height / 2 + spread),
                    )
                }
                drawRoundRect(lensFill, at, lens, corner)
                drawRoundRect(LensShine, at, lens, corner)
                drawRoundRect(LensEdge, at, lens, corner, style = Stroke(1.dp.toPx()))
            },
        )
        Row(
            Modifier
                .fillMaxSize()
                .padding(5.dp)
                .selectableGroup()
                .pointerInput(isLtr, last) {
                    val tab = size.width / (last + 1f)
                    val under = { x: Float -> (x / tab - 0.5f).coerceIn(0f, last.toFloat()) }
                    detectHorizontalDragGestures(
                        onDragStart = { dragged = under(it.x) },
                        onDragCancel = { dragged = null },
                        onDragEnd = {
                            val index = place(((dragged ?: 0f) + 0.5f).toInt().coerceIn(0, last))
                            dragged = null
                            currentTabs[index].takeIf { !it.isSelected }?.onClick?.invoke()
                        },
                    ) { change, _ ->
                        val before = dragged?.let { (it + 0.5f).toInt() }
                        dragged = under(change.position.x)
                        if (before != ((dragged ?: 0f) + 0.5f).toInt()) {
                            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        }
                    }
                },
        ) {
            tabs.forEachIndexed { index, tab ->
                // How much of the lens is over this tab
                val cover = (1f - (fast.value - place(index)).absoluteValue).coerceIn(0f, 1f)
                val color = lerp(colors.onSurface, colors.onPrimaryContainer, cover)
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
                        )
                        // A little higher, where the round lens is wider
                        .padding(bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.graphicsLayer {
                            scaleX = 1f + (0.12f + 0.1f * held.value) * cover
                            scaleY = 1f + (0.12f + 0.1f * held.value) * cover
                        },
                    ) { TabIcon(tab, color) }
                    TabLabel(tab, color, Modifier.padding(horizontal = 6.dp), smallest = 8.sp)
                }
            }
        }
    }
}

private val LensShine = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.35f),
    0.5f to Color.Transparent,
    1f to Color.White.copy(alpha = 0.1f),
)
private val LensEdge = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.8f), Color.White.copy(alpha = 0.15f)))
