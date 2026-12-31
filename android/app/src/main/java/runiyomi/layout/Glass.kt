package runiyomi.layout

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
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
 * Frosted glass with light along its edge.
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
            }
            if (!isDark) drawPath(path, Color(0x1F111111), style = Stroke(2.dp.toPx()))
            drawPath(path, edge, style = Stroke(1.2.dp.toPx()))
        }
    }
}
