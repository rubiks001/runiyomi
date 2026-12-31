package runiyomi.brand

import android.graphics.drawable.Drawable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Lies over the app while it opens, starting with what Android's own opening screen shows. The cube turns, the
 * name appears, and it's cut into manga panels that fly off. A touch goes straight to that cut.
 *
 * @param isLong for the first time: one turn for each part of the name.
 * @param hopping for how many seconds the cube hopped on Android's opening screen, or null while that is there.
 * @param signature what stands at the bottom of that screen.
 */
@Composable
fun OpeningAnimation(
    isLong: Boolean,
    hopping: Float?,
    signature: Drawable?,
    onEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var time by remember { mutableFloatStateOf(0f) }
    var cut by remember { mutableFloatStateOf(0f) }
    var isSkipped by remember { mutableStateOf(false) }
    val length = if (isLong) LONG_SECONDS else SHORT_SECONDS

    LaunchedEffect(hopping != null) {
        if (hopping == null) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (time < length && !isSkipped) withFrameNanos { time = (it - start) / 1e9f }
        val cutStart = withFrameNanos { it }
        val cutLength = if (isSkipped) CUT_SECONDS / 2 else CUT_SECONDS
        while (cut < 1f) withFrameNanos { cut = ((it - cutStart) / 1e9f / cutLength).coerceAtMost(1f) }
        onEnd()
    }

    Canvas(
        modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    isSkipped = true
                }
            },
    ) {
        if (cut == 0f) {
            drawRect(Purple)
            drawOpening(time, isLong, hopping ?: 0f)
            drawSignature(signature, 1 - time / 0.25f)
            return@Canvas
        }
        // They come apart a little first, then each flies its own way
        val apart = 1 - (1 - (cut / 0.3f).coerceAtMost(1f)).pow(3)
        val away = ((cut - 0.3f) / 0.7f).coerceIn(0f, 1f).pow(2)
        panels.forEach { panel ->
            val outline = Path().apply {
                panel.corners.forEachIndexed { i, (x, y) ->
                    val cornerX = x / 100 * size.width
                    val cornerY = y / 100 * size.height
                    if (i == 0) moveTo(cornerX, cornerY) else lineTo(cornerX, cornerY)
                }
                close()
            }
            val center = outline.getBounds().center
            withTransform({
                val far = 0.03f * apart + 1.3f * away
                translate(panel.x / 100 * size.width * far, panel.y / 100 * size.height * far)
                rotate(panel.turn * away, center)
            }) {
                clipPath(outline) {
                    drawRect(Purple)
                    drawOpening(time, isLong, hopping ?: 0f)
                }
                drawPath(outline, Color.White, style = Stroke(6.dp.toPx() * apart))
                drawPath(outline, Ink, style = Stroke(3.dp.toPx() * apart))
            }
        }
    }
}

/** Where Android puts it: 200 by 80 dp, 60 dp from the bottom. */
private fun DrawScope.drawSignature(signature: Drawable?, alpha: Float) {
    if (signature == null || alpha <= 0) return
    val left = (size.width / 2 - 100.dp.toPx()).roundToInt()
    val top = (size.height - 140.dp.toPx()).roundToInt()
    signature.setBounds(left, top, left + 200.dp.roundToPx(), top + 80.dp.roundToPx())
    signature.alpha = (alpha.coerceAtMost(1f) * 255).roundToInt()
    drawIntoCanvas { signature.draw(it.nativeCanvas) }
}

private fun DrawScope.drawOpening(time: Float, isLong: Boolean, hopping: Float) {
    // The size of Android's own opening screen, which this takes over from
    val scale = SPLASH_SCALE.dp.toPx()
    withTransform({
        translate(size.width / 2, size.height / 2)
        scale(scale, scale, Offset.Zero)
        translate(-100f, -98.6f)
    }) {
        val lift = hop(hopping, time)
        drawPose(if (isLong) longPose(time, lift) else shortPose(time, lift), CubeSkin.OnPurple)
    }

    val nameScale = min(size.width * 0.62f, 300.dp.toPx()) / NAME_WIDTH
    val nameTop = size.height / 2 + 96.dp.toPx()
    withTransform({
        translate(size.width / 2 - NAME_WIDTH / 2 * nameScale, nameTop)
        scale(nameScale, nameScale, Offset.Zero)
    }) {
        syllables.forEachIndexed { i, letters ->
            val start = if (isLong) LONG_FIRST + i * LONG_TURN + 0.05f else 0.2f + i * 0.09f
            val shown = ((time - start) / 0.25f).coerceIn(0f, 1f)
            if (shown > 0f) {
                withTransform({ translate(-26 * (1 - shown).pow(3), 0f) }) {
                    drawPath(letters, Color.White, shown, Stroke(22f))
                }
            }
        }
    }
}

/** How far the top is up, as on Android's opening screen. The hop it's in is finished, and no new one starts. */
private fun hop(hopping: Float, time: Float): Float {
    val now = hopping % HOP_SECONDS + time
    return HOP_HEIGHT * when {
        now < 0.2f -> 1 - (1 - now / 0.2f).pow(2)
        now < 0.4f -> 1 - ((now - 0.2f) / 0.2f).pow(2)
        else -> 0f
    }
}

/** The top turns once, the bottom clicks in after it. */
private fun shortPose(time: Float, lift: Float) = CubePose(
    lift = lift,
    top = 360 * part(time, 0.05f, 0.6f),
    bottom = 360 * part(time, 0.15f, 0.72f),
    squash = 0.05f * bump(time, 0.7f, 0.85f),
)

private fun longPose(time: Float, lift: Float): CubePose {
    var turned = 0f
    repeat(4) { turned += 90 * part(time, LONG_FIRST + it * LONG_TURN, LONG_FIRST + it * LONG_TURN + 0.38f) }
    val last = LONG_FIRST + 3 * LONG_TURN + 0.36f
    return CubePose(lift = lift, top = turned, bottom = turned, squash = 0.05f * bump(time, last, last + 0.22f))
}

/** @param corners in hundredths of the screen. [x], [y] and [turn] are where it flies. */
private class Panel(val corners: List<Pair<Float, Float>>, val x: Float, val y: Float, val turn: Float)

private val panels = listOf(
    Panel(listOf(0f to 0f, 41.7f to 0f, 38.3f to 46f, 0f to 50.5f), -65f, -45f, -9f),
    Panel(listOf(41.7f to 0f, 100f to 0f, 100f to 38.7f, 38.3f to 46f), 25f, -90f, 9f),
    Panel(listOf(0f to 50.5f, 28.9f to 47.1f, 24.2f to 100f, 0f to 100f), -65f, 45f, -9f),
    Panel(listOf(28.9f to 47.1f, 67.9f to 42.5f, 75.3f to 100f, 24.2f to 100f), -6f, 95f, 9f),
    Panel(listOf(67.9f to 42.5f, 100f to 38.7f, 100f to 100f, 75.3f to 100f), 75f, 35f, -9f),
)

/** ru, ni, yo and mi, as in the logo. */
private val syllables by lazy {
    listOf(
        "M11 130V86A24 24 0 0 1 35 62H46M65 51V95A24 24 0 0 0 113 95V51",
        "M143 130V86A24 24 0 0 1 191 86V130M221 51V130M221 14V36",
        "M251 51V95A24 24 0 0 0 299 95M299 51V170M329 86A24 24 0 0 1 377 86V95A24 24 0 0 1 329 95Z",
        "M407 130V84A22 22 0 0 1 451 84V130M451 84A22 22 0 0 1 495 84V130M525 51V130M525 14V36",
    ).map { PathParser().parsePathString(it).toPath() }
}

private const val NAME_WIDTH = 536f
private const val SPLASH_SCALE = 0.664f
private const val HOP_SECONDS = 0.5f
private const val HOP_HEIGHT = 0.32f
private const val SHORT_SECONDS = 0.95f
private const val LONG_FIRST = 0.2f
private const val LONG_TURN = 0.45f
private const val LONG_SECONDS = 2.4f
private const val CUT_SECONDS = 0.55f
