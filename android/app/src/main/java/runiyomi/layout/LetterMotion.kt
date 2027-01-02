package runiyomi.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/** Where a letter of the [AlphabetBar] is while the finger is close to it. */
internal class LetterMotion(val away: Dp = 0.dp, val scale: Float = 1f, val turn: Float = 0f, val alpha: Float = 1f)

/**
 * @param distance from the finger, in letters. Below 0 for those above it.
 * @param wave from 0 when nothing is touched to 1, and a little over it when it swings.
 */
internal fun AppLayout.letterMotion(distance: Float, wave: Float): LetterMotion {
    fun near(width: Float) = wave * exp(-distance * distance / width)
    return when (this) {
        // Those next to the finger come forward, the others fade
        AppLayout.SPOTLIGHT -> near(3.5f).let {
            LetterMotion(away = 20.dp * it, scale = 1f + 0.55f * it, alpha = (1f - 0.55f * (wave - it)).coerceIn(0f, 1f))
        }
        // Only the letter itself steps aside
        AppLayout.CLASSIC -> near(1f).let { LetterMotion(away = 14.dp * it, scale = 1f + 0.5f * it) }
        // Jumps from place to place, as the eye does between panels
        AppLayout.PANELS -> {
            val step = when {
                abs(distance) <= 0.5f -> 1f
                abs(distance) <= 1.5f -> 0.4f
                else -> 0f
            }
            LetterMotion(away = 34.dp * (step * wave), scale = 1f + 0.5f * step * wave)
        }
        // Pulled out like a book, and its neighbours lean into the gap
        AppLayout.SHELF -> near(2.2f).let {
            LetterMotion(away = 30.dp * it, scale = 1f + 0.3f * it, turn = distance.coerceIn(-2f, 2f) * 16f * it)
        }
        // The others go dark for the large one
        AppLayout.POSTER -> near(1.6f).let {
            LetterMotion(away = 10.dp * it, scale = 1f + 0.7f * it, alpha = (1f - 0.65f * (wave - it)).coerceIn(0f, 1f))
        }
        // They stay in line, only the ruler next to them moves
        AppLayout.INDEX -> LetterMotion(scale = 1f + 0.25f * near(1f))
        // Held like a hand of cards
        AppLayout.DECK -> near(9f).let {
            LetterMotion(away = 42.dp * it, scale = 1f + 0.55f * it, turn = distance.coerceIn(-4f, 4f) * 9f * it)
        }
        AppLayout.GLASS -> near(7f).let { LetterMotion(away = 46.dp * it, scale = 1f + 0.9f * it) }
        // Tipped out of the row by its upper end
        AppLayout.BOOKCASE -> near(1.2f).let { LetterMotion(away = 24.dp * it, scale = 1f + 0.45f * it, turn = -14f * it) }
        // Three sizes, like the tiles
        AppLayout.MOSAIC -> {
            val step = when {
                abs(distance) <= 0.5f -> 1f
                abs(distance) <= 1.5f -> 0.5f
                abs(distance) <= 2.5f -> 0.2f
                else -> 0f
            }
            LetterMotion(away = 18.dp * (step * wave), scale = 1f + 0.7f * step * wave)
        }
        // Stays in its column, and the others turn grey
        AppLayout.MAGAZINE -> near(0.8f).let {
            LetterMotion(scale = 1f + 0.6f * it, alpha = (1f - 0.55f * (wave - it)).coerceIn(0f, 1f))
        }
    }
}

/** How much the letters swing before they stand still. */
internal val AppLayout.letterDamping: Float
    get() = when (this) {
        AppLayout.CLASSIC, AppLayout.INDEX, AppLayout.POSTER, AppLayout.MAGAZINE -> 1f
        AppLayout.PANELS, AppLayout.MOSAIC -> 0.7f
        AppLayout.SPOTLIGHT, AppLayout.SHELF, AppLayout.DECK, AppLayout.GLASS, AppLayout.BOOKCASE -> 0.5f
    }

internal val AppLayout.letterShape: Shape
    get() = when (this) {
        AppLayout.SPOTLIGHT, AppLayout.CLASSIC, AppLayout.GLASS -> CircleShape
        AppLayout.PANELS, AppLayout.MAGAZINE -> RoundedCornerShape(0.dp)
        AppLayout.SHELF, AppLayout.INDEX, AppLayout.BOOKCASE -> RoundedCornerShape(2.dp)
        AppLayout.POSTER, AppLayout.DECK, AppLayout.MOSAIC -> RoundedCornerShape(5.dp)
    }

/** A drop whose tip points to the letters. */
private val Drop = GenericShape { size, direction ->
    val isLtr = direction == LayoutDirection.Ltr
    fun x(part: Float) = size.width * if (isLtr) part else 1 - part
    moveTo(x(1.18f), size.height / 2)
    cubicTo(x(0.98f), size.height * 0.24f, x(0.8f), 0f, x(0.5f), 0f)
    cubicTo(x(0.22f), 0f, x(0f), size.height * 0.22f, x(0f), size.height / 2)
    cubicTo(x(0f), size.height * 0.78f, x(0.22f), size.height, x(0.5f), size.height)
    cubicTo(x(0.8f), size.height, x(0.98f), size.height * 0.76f, x(1.18f), size.height / 2)
    close()
}

/** A bookmark with a notch at the end that hangs out. */
private val Bookmark = GenericShape { size, direction ->
    val isLtr = direction == LayoutDirection.Ltr
    fun x(part: Float) = size.width * if (isLtr) part else 1 - part
    moveTo(x(1f), 0f)
    lineTo(x(0f), 0f)
    lineTo(x(0.2f), size.height / 2)
    lineTo(x(0f), size.height)
    lineTo(x(1f), size.height)
    close()
}

private val BubbleShine = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.5f),
    0.5f to Color.Transparent,
    1f to Color.White.copy(alpha = 0.15f),
)

/**
 * The letter the finger is at, large enough to be read next to it.
 *
 * @param y the height of the finger.
 * @param appear from 0 to 1, and a little over it when it swings.
 */
@Composable
internal fun BoxScope.ChosenLetter(
    layout: AppLayout,
    letter: String,
    index: Int,
    y: Density.() -> Float,
    appear: () -> Float,
) {
    val colors = MaterialTheme.colorScheme
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    // Alternately to the left and to the right
    val lean = if (index % 2 == 0) 1f else -1f

    /** At the height of the finger, and growing from the side the letters are on. */
    fun Modifier.atFinger(height: Dp, end: Dp, origin: Float = 1f, turn: Float = 0f) = align(Alignment.TopEnd)
        .offset { IntOffset(0, (y() - height.toPx() / 2).roundToInt()) }
        .padding(end = end)
        .graphicsLayer {
            val scale = appear().coerceAtLeast(0f)
            alpha = scale.coerceAtMost(1f)
            scaleX = scale
            scaleY = scale
            rotationZ = turn
            transformOrigin = TransformOrigin(if (isLtr) origin else 1f - origin, 0.5f)
        }

    when (layout) {
        // Glows, and the glow fades towards its edge
        AppLayout.SPOTLIGHT -> Box(
            modifier = Modifier
                .atFinger(96.dp, end = 44.dp)
                .size(96.dp)
                .drawBehind {
                    repeat(3) { drawCircle(colors.primary, size.minDimension * (0.5f - it * 0.06f), alpha = 0.14f) }
                    drawCircle(colors.primary, size.minDimension * 0.32f)
                },
            contentAlignment = Alignment.Center,
        ) { Letter(letter, colors.onPrimary) }

        AppLayout.CLASSIC -> Box(
            modifier = Modifier.atFinger(56.dp, end = 58.dp).size(56.dp).background(colors.primaryContainer, Drop),
            contentAlignment = Alignment.Center,
        ) { Letter(letter, colors.onPrimaryContainer) }

        AppLayout.PANELS -> Box(
            modifier = Modifier
                .atFinger(64.dp, end = 76.dp, turn = 5f * lean)
                .size(92.dp, 64.dp)
                .background(lineColor, Slanted)
                .padding(panelLine)
                .background(colors.background, Slanted)
                .padding(panelLine)
                .background(colors.primaryContainer, Slanted),
            contentAlignment = Alignment.Center,
        ) { Letter(letter, colors.onPrimaryContainer) }

        AppLayout.SHELF -> Box(
            modifier = Modifier
                .atFinger(46.dp, end = 62.dp)
                .size(86.dp, 46.dp)
                .floating(RoundedCornerShape(4.dp), colors.background.luminance() < 0.5f) { 0.4f }
                .background(colors.primary, Bookmark)
                .padding(start = 14.dp),
            contentAlignment = Alignment.Center,
        ) { Letter(letter, colors.onPrimary) }

        // As large as on a poster, in the middle of the page
        AppLayout.POSTER -> Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val scale = appear().coerceIn(0f, 1f)
                    alpha = scale
                    scaleX = 1.35f - 0.35f * scale
                    scaleY = 1.35f - 0.35f * scale
                }
                .background(
                    Brush.radialGradient(listOf(colors.background.copy(alpha = 0.85f), Color.Transparent)),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = letter,
                color = colors.primary,
                style = MaterialTheme.typography.displayLarge.copy(fontSize = 220.sp, lineHeight = 230.sp),
                maxLines = 1,
            )
        }

        // A ruler across the page with a tab, as in an address book
        AppLayout.INDEX -> Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(0, (y() - 22.dp.toPx()).roundToInt()) }
                .padding(end = AlphabetBarWidth)
                .fillMaxWidth()
                .height(44.dp)
                .graphicsLayer {
                    val part = appear().coerceIn(0f, 1f)
                    alpha = part
                    scaleX = part
                    transformOrigin = TransformOrigin(if (isLtr) 1f else 0f, 0.5f)
                }
                .drawBehind {
                    drawLine(colors.primary, Offset(0f, center.y), Offset(size.width, center.y), 2.dp.toPx())
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .padding(start = 16.dp)
                    .size(54.dp, 44.dp)
                    .background(colors.primary, RoundedCornerShape(4.dp)),
                contentAlignment = Alignment.Center,
            ) { Letter(letter, colors.onPrimary) }
        }

        AppLayout.DECK -> Box(Modifier.atFinger(84.dp, end = 88.dp, turn = 4f * lean)) {
            val shape = RoundedCornerShape(10.dp)
            val card = Modifier.size(60.dp, 84.dp)
            for (behind in 2 downTo 1) {
                Box(
                    card
                        .graphicsLayer {
                            rotationZ = -9f * behind * appear()
                            transformOrigin = TransformOrigin(1f, 1f)
                        }
                        .background(colors.surfaceVariant, shape)
                        .border(1.dp, colors.outline, shape),
                )
            }
            Box(
                modifier = card
                    .floating(shape, colors.background.luminance() < 0.5f) { 0.5f }
                    .background(colors.primaryContainer, shape)
                    .border(1.dp, colors.outline, shape),
                contentAlignment = Alignment.Center,
            ) { Letter(letter, colors.onPrimaryContainer) }
        }

        AppLayout.GLASS -> Box(
            modifier = Modifier
                .atFinger(64.dp, end = 96.dp)
                .size(64.dp)
                .floating(CircleShape, colors.background.luminance() < 0.5f, appear)
                .background(colors.primaryContainer, CircleShape)
                .background(BubbleShine, CircleShape)
                .border(1.dp, BubbleShine, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Letter(letter, colors.onPrimaryContainer) }

        // The back of a book, tipped over by the finger
        AppLayout.BOOKCASE -> Box(
            modifier = Modifier
                .atFinger(92.dp, end = 70.dp, turn = if (isLtr) -9f else 9f)
                .size(50.dp, 92.dp)
                .spine(colors.primaryContainer),
            contentAlignment = Alignment.Center,
        ) { Letter(letter, colors.onPrimaryContainer) }

        AppLayout.MOSAIC -> Row(
            modifier = Modifier.atFinger(76.dp, end = 64.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val tile = RoundedCornerShape(16.dp)
            Box(
                modifier = Modifier.size(76.dp).background(colors.ink, tile),
                contentAlignment = Alignment.Center,
            ) { Letter(letter, colors.onInk) }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(35.dp).background(colors.primary, RoundedCornerShape(10.dp)))
                Box(Modifier.size(35.dp).background(colors.secondaryContainer, RoundedCornerShape(10.dp)))
            }
        }

        // An initial, as at the start of an article
        AppLayout.MAGAZINE -> Box(
            modifier = Modifier
                .atFinger(104.dp, end = 52.dp)
                .size(92.dp, 104.dp)
                .background(colors.background)
                .border(1.dp, lineColor)
                .topRule(headRule),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = letter,
                color = colors.primary,
                style = MaterialTheme.typography.displayLarge.copy(fontSize = 64.sp, lineHeight = 72.sp),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun Letter(letter: String, color: Color) =
    Text(text = letter, color = color, style = MaterialTheme.typography.headlineMedium, maxLines = 1)
