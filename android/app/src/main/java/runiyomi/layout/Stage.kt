package runiyomi.layout

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/** The colours of a card that shows one manga: pale by day, deep at night. */
internal class StageColors(
    val back: Color,
    /** Around the cover. */
    val glow: Color,
    val text: Color,
    val accent: Color,
    val button: Color,
    val onButton: Color,
)

/** @param tone of the cover. Without one the card has the theme's colour. */
@Composable
internal fun stageColors(tone: CoverTone? = null): StageColors {
    val of = tone ?: MaterialTheme.colorScheme.tone
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val fade = tween<Color>(durationMillis = 500)
    val night = of.atNight()
    // At night it stays close to the other cards, and the colour only comes from the glow
    val card = MaterialTheme.colorScheme.surfaceContainer
    val back by animateColorAsState(
        if (isDark) lerp(card, night.color(0.5f, 0.2f), 0.45f) else of.color(0.75f, 0.94f),
        fade,
        label = "back",
    )
    val glow by animateColorAsState(
        if (isDark) night.color(0.5f, 0.31f) else of.color(0.85f, 0.8f),
        fade,
        label = "glow",
    )
    return StageColors(
        back = back,
        glow = glow,
        text = if (isDark) Color.White else PanelInk,
        // The app's own, as a strong yellow or green would turn to mud by day
        accent = MaterialTheme.colorScheme.primary,
        button = MaterialTheme.colorScheme.primaryContainer,
        onButton = MaterialTheme.colorScheme.onPrimaryContainer,
    )
}

/** A dark yellow is olive, so it becomes amber. The greens next to it follow, so that no colour is left out. */
internal fun CoverTone.atNight(): CoverTone = when (hue) {
    in 38f..66f -> copy(hue = 38f)
    in 66f..80f -> copy(hue = 38f + (hue - 66f) * 3f)
    else -> this
}

private val ColorScheme.tone: CoverTone
    get() {
        val max = maxOf(primary.red, primary.green, primary.blue)
        val min = minOf(primary.red, primary.green, primary.blue)
        val range = max - min
        if (range < 0.02f) return CoverTone(0f, 0f)
        val hue = 60f * when (max) {
            primary.red -> ((primary.green - primary.blue) / range + 6f) % 6f
            primary.green -> (primary.blue - primary.red) / range + 2f
            else -> (primary.red - primary.green) / range + 4f
        }
        return CoverTone(hue, 0.6f)
    }

/**
 * A card with a soft glow behind the cover that is on it.
 *
 * @param power from 0 to 1.
 */
internal fun Modifier.stage(
    colors: StageColors,
    center: DrawScope.() -> Offset,
    radius: DrawScope.() -> Float,
    power: () -> Float = { 1f },
) = drawBehind {
    drawRect(colors.back)
    val strength = power().coerceIn(0f, 1f)
    if (strength == 0f) return@drawBehind
    drawRect(
        Brush.radialGradient(
            0f to colors.glow.copy(alpha = 0.9f * strength),
            0.5f to colors.glow.copy(alpha = 0.5f * strength),
            1f to colors.glow.copy(alpha = 0f),
            center = center(),
            radius = radius(),
        ),
    )
}
