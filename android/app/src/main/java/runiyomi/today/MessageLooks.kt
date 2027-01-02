package runiyomi.today

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.util.system.animatorDurationScale
import runiyomi.brand.CubeAnimation
import runiyomi.brand.CubeScene
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

private const val TAU = 2 * PI.toFloat()
private val Gold = Color(0xFFFFD166)
private val Pink = Color(0xFFFF8FAB)
private val Lilac = Color(0xFFC4B5FD)
private val Mint = Color(0xFF7CE0C3)
private val Purple = Color(0xFF7C3AED)

/** What a message can look like. The website draws the same in looks.js, so a change here belongs there too. */
enum class MessageLook(val id: String, internal val isDark: Boolean, internal val paint: DrawScope.(t: Float) -> Unit) {
    NEW_YEAR("newyear", true, { fireworks(it) }),
    RELEASE("release", true, { rays(it) }),
    PARTY("party", false, { confetti(it) }),
    THANKS("thanks", false, { hearts(it) }),
    NOTICE("notice", false, { rings(it) }),
    ;

    companion object {
        /** Null for a plain one, and for looks that only a newer version knows. */
        fun of(id: String?): MessageLook? = entries.find { it.id == id }
    }
}

/** The moving picture above a message. It stands still for people who have animations turned off. */
@Composable
internal fun LookPicture(look: MessageLook, height: Dp, modifier: Modifier = Modifier, cube: Dp = 104.dp, scene: CubeScene = CubeScene.DONE, runs: Int = 1) {
    val isStill = LocalContext.current.animatorDurationScale == 0f
    var time by remember { mutableFloatStateOf(1.9f) }
    LaunchedEffect(look, isStill) {
        if (isStill) return@LaunchedEffect
        val began = withFrameNanos { it }
        while (true) withFrameNanos { time = (it - began) / 1e9f + 1.2f }
    }
    Box(modifier.fillMaxWidth().height(height).clipToBounds(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { look.paint(this, time) }
        if (cube > 0.dp) CubeAnimation(scene, Modifier.height(cube), runs = runs, isOnDark = look.isDark)
    }
}

/** Always the same number for the same [i], from 0 to 1. */
private fun some(i: Int): Float {
    val n = sin(i * 12.9898f + 4.1f) * 43758.5453f
    return n - floor(n)
}

private fun DrawScope.sky(from: Long, to: Long) = drawRect(Brush.verticalGradient(listOf(Color(from), Color(to))))

private fun DrawScope.fireworks(t: Float) {
    val (w, h) = size
    sky(0xFF130A2A, 0xFF4C1D95)
    for (i in 0..<34) {
        drawCircle(Color.White, h * (0.004f + 0.006f * some(i + 7)), Offset(some(i + 50) * w, some(i + 90) * h), alpha = 0.25f + 0.6f * abs(sin(t * (0.6f + some(i)) + i)))
    }
    listOf(Triple(0.17f, 0.36f, Gold), Triple(0.83f, 0.3f, Pink), Triple(0.33f, 0.24f, Lilac), Triple(0.7f, 0.58f, Mint), Triple(0.1f, 0.72f, Pink)).forEachIndexed { i, (x, y, color) ->
        val p = ((t + i * 0.72f) % 3.6f) / 2.4f
        if (p >= 1) return@forEachIndexed
        if (p < 0.25f) {
            val left = 1 - p / 0.25f
            val at = h + (y * h - h) * (1 - left * left)
            drawLine(color, Offset(x * w, at), Offset(x * w, at + h * 0.09f * left), h * 0.011f, StrokeCap.Round, alpha = 0.8f)
            return@forEachIndexed
        }
        val open = (p - 0.25f) / 0.75f
        val far = h * 0.27f * (1 - (1 - open) * (1 - open) * (1 - open))
        val near = far * (0.55f + 0.35f * open)
        val center = Offset(x * w, y * h + h * 0.07f * open * open)
        for (ray in 0..<14) {
            val way = (ray / 14f * TAU + i).let { Offset(cos(it), sin(it)) }
            drawLine(color, center + way * near, center + way * far, h * 0.014f * (1 - 0.5f * open), StrokeCap.Round, alpha = min(1f, 2 * (1 - open)))
        }
    }
}

private fun DrawScope.rays(t: Float) {
    val (w, h) = size
    sky(0xFF8B5CF6, 0xFF5B21B6)
    val far = hypot(w, h)
    val center = Offset(w / 2, h * 0.55f)
    for (ray in 0..<12) {
        val a = ray / 12f * TAU + t * 0.14f
        val path = Path().apply {
            moveTo(center.x, center.y)
            lineTo(center.x + far * cos(a), center.y + far * sin(a))
            lineTo(center.x + far * cos(a + TAU / 24), center.y + far * sin(a + TAU / 24))
            close()
        }
        drawPath(path, Color.White, alpha = 0.1f)
    }
    for (ring in 0..<3) {
        val p = (t * 0.32f + ring / 3f) % 1
        drawCircle(Color.White, h * (0.28f + 0.75f * p), center, alpha = 0.45f * (1 - p), style = Stroke(h * 0.012f))
    }
}

private fun DrawScope.confetti(t: Float) {
    val (w, h) = size
    sky(0xFFF1EDFB, 0xFFDDD0FB)
    val colors = listOf(Purple, Pink, Gold, Mint, Lilac)
    for (i in 0..<46) {
        val p = (t * (0.1f + 0.09f * some(i)) + some(i + 30)) % 1
        val at = Offset(some(i + 60) * w + sin(t * 1.4f + i) * h * 0.05f, (p * 1.2f - 0.1f) * h)
        val side = h * (0.03f + 0.025f * some(i + 9))
        val tall = side * abs(cos(t * 3 + i))
        rotate((t * (1 + some(i + 3)) + i) * 180 / PI.toFloat(), at) {
            drawRect(colors[i % 5], at - Offset(side / 2, tall / 2), Size(side, tall))
        }
    }
}

private fun DrawScope.hearts(t: Float) {
    val (w, h) = size
    sky(0xFFFDE4EC, 0xFFEADFFB)
    for (i in 0..<16) {
        val p = (t * (0.07f + 0.06f * some(i)) + some(i + 20)) % 1
        val s = h * (0.045f + 0.055f * some(i + 5))
        val x = (i + 0.5f) / 16 * w + sin(t + i) * h * 0.05f
        val y = (1.12f - p * 1.25f) * h
        val heart = Path().apply {
            moveTo(x, y + s)
            cubicTo(x - s * 1.6f, y - s * 0.1f, x - s * 0.8f, y - s * 1.1f, x, y - s * 0.3f)
            cubicTo(x + s * 0.8f, y - s * 1.1f, x + s * 1.6f, y - s * 0.1f, x, y + s)
        }
        drawPath(heart, if (i % 3 != 0) Pink else Purple, alpha = minOf(1f, 4 * p, 4 * (1 - p)) * 0.9f)
    }
}

private fun DrawScope.rings(t: Float) {
    val (w, h) = size
    sky(0xFFFFF4D6, 0xFFFFE3A3)
    for (ring in 0..<4) {
        val p = (t * 0.25f + ring / 4f) % 1
        drawCircle(Color(0xFFF59E0B), h * (0.25f + 0.95f * p), Offset(w / 2, h * 0.55f), alpha = 0.5f * (1 - p), style = Stroke(h * 0.03f))
    }
}
