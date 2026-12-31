package runiyomi.layout

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp

/** What is seen through the glass on top of it. */
@Stable
internal class Backdrop(val layer: GraphicsLayer) {
    var position by mutableStateOf(Offset.Zero)
}

@Composable
internal fun rememberBackdrop(): Backdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { Backdrop(layer) }
}

/** Android can only blur since version 12. Before that the glass is just less clear. */
private val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

internal fun Modifier.seenThrough(backdrop: Backdrop): Modifier {
    if (!canBlur) return this
    return onGloballyPositioned { backdrop.position = it.positionInRoot() }.drawWithContent {
        backdrop.layer.record { this@drawWithContent.drawContent() }
        drawLayer(backdrop.layer)
    }
}

/**
 * The shadows of something that floats above the page: a narrow one where it is close and a wide one from the light
 * above.
 *
 * What floats has to hide them where it is itself, or they show through.
 *
 * @param lift how high it is, 0 on the page and 1 at rest. More than that while it is held.
 */
internal fun Modifier.floating(shape: Shape, isDark: Boolean, lift: () -> Float = { 1f }): Modifier {
    // At night there is less light to take away, so it takes more to be seen
    val strength = if (isDark) 0.75f else 0.4f
    return dropShadow(shape) {
        val height = lift().coerceIn(0f, 2.5f)
        // What lies low has a narrower shadow
        radius = (10 + 18 * height.coerceAtMost(1f)).dp.toPx()
        offset = Offset(0f, 12.dp.toPx() * height)
        color = Color.Black
        alpha = strength * (0.35f + 0.65f * height.coerceAtMost(1f))
    }.dropShadow(shape) {
        val height = lift().coerceIn(0f, 2.5f)
        radius = (4 + 3 * height.coerceAtMost(1f)).dp.toPx()
        offset = Offset(0f, 3.dp.toPx() * height)
        color = Color.Black
        alpha = strength * 0.75f
    }
}

/**
 * Thick frosted glass with light along its edge.
 *
 * @param page the colour below [backdrop], which only holds what is drawn on it.
 */
@Composable
internal fun Modifier.glass(backdrop: Backdrop, shape: Shape, tint: Color, page: Color): Modifier {
    val blurred = rememberGraphicsLayer()
    var position by remember { mutableStateOf(Offset.Zero) }
    val isDark = page.luminance() < 0.5f
    return onGloballyPositioned { position = it.positionInRoot() }.drawWithCache {
        val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
        val radius = 18.dp.toPx()
        val sheen = Brush.verticalGradient(
            0f to Color.White.copy(alpha = if (isDark) 0.16f else 0.55f),
            0.45f to Color.White.copy(alpha = 0f),
            1f to Color.White.copy(alpha = if (isDark) 0.05f else 0.2f),
        )
        // The lower side of the glass is further from the light, which makes it look thick
        val depth = Brush.verticalGradient(
            0f to Color.Transparent,
            0.55f to Color.Transparent,
            1f to Color.Black.copy(alpha = if (isDark) 0.35f else 0.12f),
        )
        val edge = Brush.verticalGradient(
            0f to Color.White.copy(alpha = if (isDark) 0.5f else 0.95f),
            0.5f to Color.White.copy(alpha = if (isDark) 0.08f else 0.35f),
            1f to Color.White.copy(alpha = if (isDark) 0.25f else 0.7f),
        )
        onDrawBehind {
            clipPath(path) {
                if (canBlur) {
                    blurred.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                    val offset = backdrop.position - position
                    blurred.record {
                        drawRect(page)
                        translate(offset.x, offset.y) { drawLayer(backdrop.layer) }
                    }
                    drawLayer(blurred)
                    drawRect(tint)
                } else {
                    drawRect(page)
                    drawRect(tint, alpha = 0.9f)
                }
                drawRect(sheen)
                drawPath(path, depth, style = Stroke(9.dp.toPx()))
            }
            if (!isDark) drawPath(path, Color(0x1F111111), style = Stroke(2.dp.toPx()))
            drawPath(path, edge, style = Stroke(1.2.dp.toPx()))
        }
    }
}

internal val GlassPlateShape = RoundedCornerShape(22.dp)

internal fun glassSheen(isDark: Boolean) = Brush.verticalGradient(
    0f to Color.White.copy(alpha = if (isDark) 0.1f else 0.6f),
    0.5f to Color.White.copy(alpha = 0f),
    1f to Color.Black.copy(alpha = if (isDark) 0.18f else 0.05f),
)

internal fun glassEdge(isDark: Boolean) = Brush.verticalGradient(
    0f to Color.White.copy(alpha = if (isDark) 0.4f else 0.95f),
    1f to if (isDark) Color.White.copy(alpha = 0.1f) else Color.Black.copy(alpha = 0.12f),
)

/** A piece of glass in a list, just above the page. [colors] shine through it. */
@Composable
internal fun GlassPlate(modifier: Modifier, colors: @Composable BoxScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.background.luminance() < 0.5f
    Box(
        modifier.floating(GlassPlateShape, isDark) { 0.35f }.clip(GlassPlateShape).background(scheme.card)
            .border(1.2.dp, glassEdge(isDark), GlassPlateShape),
    ) {
        Box(Modifier.matchParentSize().alpha(if (isDark) 0.45f else 0.4f), content = colors)
        Box(Modifier.matchParentSize().background(glassSheen(isDark)))
    }
}
