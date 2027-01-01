package runiyomi.brand

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toIntSize

/**
 * Shows a picture as something that came apart: without colour, and cut along the seam between the cube's layers into
 * two halves that don't meet anymore.
 *
 * @param hasSign whether a cube without its lid is in the middle, where there is enough room for it.
 */
fun Modifier.halvesApart(hasSign: Boolean): Modifier = drawWithCache {
    val layer = obtainGraphicsLayer().apply { colorFilter = WithoutColour }
    val (width, height) = size
    val gap = (width * 0.024f).coerceAtLeast(1.dp.toPx())
    val shift = width * 0.032f
    // As steep as the edges of the cube, and lowest where its corner is
    val side = height * 0.5f - width * 0.12f
    val middle = height * 0.5f + width * 0.12f
    // Wide pictures are behind text, which starts at the other end
    val corner = when {
        width < height * 1.8f -> width / 2
        layoutDirection == LayoutDirection.Rtl -> width * 0.16f
        else -> width * 0.84f
    }
    val upper = Path().apply {
        moveTo(0f, 0f)
        lineTo(width, 0f)
        lineTo(width, side)
        lineTo(corner, middle)
        lineTo(0f, side)
        close()
    }
    val lower = Path().apply {
        moveTo(0f, height)
        lineTo(width, height)
        lineTo(width, side)
        lineTo(corner, middle)
        lineTo(0f, side)
        close()
    }
    val sign = (width * 0.34f).coerceAtMost(56.dp.toPx())
    val showsSign = hasSign && sign > 22.dp.toPx() && height > sign * 2
    onDrawWithContent {
        layer.record(size = size.toIntSize()) { this@onDrawWithContent.drawContent() }
        translate(shift, -gap) { clipPath(upper) { drawLayer(layer) } }
        translate(-shift * 0.6f, gap) { clipPath(lower) { drawLayer(layer) } }
        if (showsSign) {
            val middleOfSign = Offset(corner, height / 2)
            drawCircle(Color.White, sign / 2, middleOfSign)
            val scale = sign * 0.56f / CUBE_HEIGHT
            withTransform({
                translate(middleOfSign.x, middleOfSign.y)
                scale(scale, scale, Offset.Zero)
                translate(-CUBE_LEFT - CUBE_WIDTH / 2, -CUBE_TOP - CUBE_HEIGHT / 2)
            }) {
                drawPose(WithoutLid, CubeSkin(Ink, Color.White, Purple, Color.White, inkOnLid = Ink))
            }
        }
    }
}

private val WithoutColour = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

private val WithoutLid = CubePose(top = 8f, topShift = Offset(34f, -20f), dim = 1f)
