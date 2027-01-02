package tachiyomi.presentation.core.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** How the handle at the edge of a long list looks, and what it does while it's held. */
enum class HandleStyle {
    /** Plain, and a bit wider while it's held. */
    PILL,

    /** A piece of glass that floats above the page. */
    GLASS,

    /** A panel with a thick frame that leans over. */
    PANEL,

    /** A bookmark that is pulled out. */
    BOOKMARK,

    /** A thin line that gets thick. */
    LINE,

    /** The tab of an index card that is pulled out. */
    TAB,

    /** A card, with others behind it that fan out. */
    CARDS,

    /** A lamp that lights up the page next to it. */
    LAMP,

    /** The back of a book that is tipped out of its row. */
    BOOK,

    /** Two tiles, of which one grows. */
    TILE,

    /** A line down the column, with a block on it. */
    RULE,
    ;

    /** Comes out of the edge of the screen instead of floating next to it. */
    val isAtEdge get() = this != PILL && this != GLASS && this != LAMP
}

val LocalHandleStyle = staticCompositionLocalOf { HandleStyle.PILL }

@Composable
fun Modifier.scrollHandle(style: HandleStyle, color: Color, isHeld: Boolean, alpha: () -> Float): Modifier {
    val held by animateFloatAsState(if (isHeld) 1f else 0f, spring(0.5f, Spring.StiffnessMediumLow), label = "held")
    if (style == HandleStyle.GLASS) return glass(color, LocalLayoutDirection.current == LayoutDirection.Ltr, { held }, alpha)
    val line = MaterialTheme.colorScheme.onBackground
    val page = MaterialTheme.colorScheme.background
    val card = MaterialTheme.colorScheme.surfaceVariant
    val onColor = MaterialTheme.colorScheme.onPrimary
    // Wide enough for everything that is pulled out
    return width(28.dp)
        .graphicsLayer {
            this.alpha = alpha()
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }
        .drawBehind {
            // Drawn for the right edge, the left one is its mirror image
            scale(if (layoutDirection == LayoutDirection.Ltr) 1f else -1f, 1f) {
                when (style) {
                    HandleStyle.PILL, HandleStyle.GLASS -> bar(color, 12.dp.toPx() + 4.dp.toPx() * held)
                    HandleStyle.LINE -> bar(color, 4.dp.toPx() + 10.dp.toPx() * held)
                    HandleStyle.PANEL -> panel(line, page, color, held)
                    HandleStyle.BOOKMARK -> bookmark(color, held)
                    HandleStyle.TAB -> tab(color, onColor, held)
                    HandleStyle.CARDS -> cards(color, card, line, held)
                    HandleStyle.LAMP -> lamp(color, held)
                    HandleStyle.BOOK -> book(color, onColor, held)
                    HandleStyle.TILE -> tiles(color, line, held)
                    HandleStyle.RULE -> rule(color, line, held)
                }
            }
        }
}

private fun DrawScope.bar(color: Color, width: Float) =
    drawRoundRect(color, Offset(size.width - width, 0f), Size(width, size.height), CornerRadius(width / 2))

private fun DrawScope.panel(line: Color, page: Color, color: Color, held: Float) {
    fun path(inset: Float) = Path().apply {
        val left = size.width - 14.dp.toPx() - 10.dp.toPx() * held + inset
        val right = size.width - inset
        val lean = 8.dp.toPx() * held
        moveTo(left, inset + lean)
        lineTo(right, inset)
        lineTo(right, size.height - inset - lean)
        lineTo(left, size.height - inset)
        close()
    }
    drawPath(path(0f), line)
    drawPath(path(2.5.dp.toPx()), page)
    drawPath(path(4.dp.toPx()), color)
}

private fun DrawScope.bookmark(color: Color, held: Float) {
    val left = size.width - 14.dp.toPx() - 12.dp.toPx() * held
    val middle = size.height / 2
    val half = 13.dp.toPx()
    val path = Path().apply {
        moveTo(size.width, middle - half)
        lineTo(left, middle - half)
        lineTo(left + 6.dp.toPx(), middle)
        lineTo(left, middle + half)
        lineTo(size.width, middle + half)
        close()
    }
    drawPath(path, color)
}

private fun DrawScope.tab(color: Color, onColor: Color, held: Float) {
    val width = 14.dp.toPx() + 12.dp.toPx() * held
    val left = size.width - width
    val corner = CornerRadius(4.dp.toPx())
    // Goes on beyond the edge, where there are no corners
    drawRoundRect(color, Offset(left, 0f), Size(width + corner.x, size.height), corner)
    for (row in -1..1) {
        val y = size.height / 2 + row * 5.dp.toPx()
        drawLine(onColor, Offset(left + 4.dp.toPx(), y), Offset(size.width - 4.dp.toPx(), y), 1.5.dp.toPx())
    }
}

private fun DrawScope.lamp(color: Color, held: Float) {
    val width = 10.dp.toPx()
    val glow = held.coerceIn(0f, 1f)
    // Gets weaker with the distance
    for (step in 1..4) {
        val spread = step * 4.5.dp.toPx() * glow
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width - width - spread, -spread * 0.5f),
            size = Size(width + spread, size.height + spread),
            cornerRadius = CornerRadius(width / 2 + spread),
            alpha = 0.2f * glow,
        )
    }
    bar(color, width)
}

private fun DrawScope.book(color: Color, onColor: Color, held: Float) {
    val width = 16.dp.toPx()
    val left = size.width - width
    // By its upper end, and it stays on its lower one
    rotate(-9f * held, Offset(size.width, size.height)) {
        drawRoundRect(color, Offset(left, 0f), Size(width, size.height), CornerRadius(2.dp.toPx()))
        listOf(5.dp, 8.dp).forEach {
            for (y in listOf(it.toPx(), size.height - it.toPx())) {
                drawLine(onColor, Offset(left, y), Offset(size.width, y), 1.dp.toPx(), alpha = 0.7f)
            }
        }
    }
}

private fun DrawScope.tiles(color: Color, line: Color, held: Float) {
    val gap = 3.dp.toPx()
    val corner = CornerRadius(5.dp.toPx())
    val big = size.height * (0.5f + 0.2f * held) - gap / 2
    val right = size.width - 2.dp.toPx()
    val width = 14.dp.toPx() + 11.dp.toPx() * held
    drawRoundRect(color, Offset(right - width, 0f), Size(width, big), corner)
    drawRoundRect(line, Offset(right - 14.dp.toPx(), big + gap), Size(14.dp.toPx(), size.height - big - gap), corner)
}

private fun DrawScope.rule(color: Color, line: Color, held: Float) {
    val thin = 2.dp.toPx()
    val x = size.width - 5.dp.toPx()
    drawRect(line, Offset(x - thin / 2, 0f), Size(thin, size.height))
    val width = 9.dp.toPx() + 14.dp.toPx() * held
    val height = size.height * 0.5f
    drawRect(color, Offset(size.width - width, (size.height - height) / 2), Size(width, height))
}

private fun DrawScope.cards(color: Color, card: Color, line: Color, held: Float) {
    val width = 14.dp.toPx()
    val height = size.height * 0.8f
    val corner = CornerRadius(3.dp.toPx())
    val place = Offset(size.width - width - 2.dp.toPx(), (size.height - height) / 2)
    for (behind in 2 downTo 1) {
        rotate(-(3f + 11f * held) * behind, Offset(size.width, place.y + height)) {
            drawRoundRect(line, place, Size(width, height), corner, alpha = 0.6f)
            drawRoundRect(card, place + Offset(1.dp.toPx(), 1.dp.toPx()), Size(width - 2.dp.toPx(), height - 2.dp.toPx()), corner)
        }
    }
    drawRoundRect(color, place, Size(width, height), corner)
}

private fun Modifier.glass(color: Color, isLtr: Boolean, held: () -> Float, alpha: () -> Float): Modifier {
    val shine = Brush.horizontalGradient(
        0f to Color.White.copy(alpha = 0.7f),
        0.5f to Color.White.copy(alpha = 0.1f),
        1f to Color.White.copy(alpha = 0.35f),
    )
    return width(16.dp)
        .graphicsLayer {
            this.alpha = alpha()
            // The shadow is outside of the handle, where a layer of its own would cut it off
            compositingStrategy = CompositingStrategy.ModulateAlpha
            scaleX = 1f + 0.35f * held()
            scaleY = 1f + 0.12f * held()
            // Away from the edge, which would cut it off
            transformOrigin = TransformOrigin(if (isLtr) 1f else 0f, 0.5f)
        }
        .dropShadow(CircleShape) {
            radius = 10.dp.toPx()
            offset = Offset(0f, (4.dp + 4.dp * held()).toPx())
            this.color = Color.Black
            this.alpha = 0.4f
        }
        .background(Color.White, CircleShape)
        .background(color.copy(alpha = 0.5f), CircleShape)
        .background(shine, CircleShape)
        .border(1.dp, Color.White.copy(alpha = 0.75f), CircleShape)
}
