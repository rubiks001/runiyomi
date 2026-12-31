package runiyomi.brand

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin

/** What appears on top of the cube. */
enum class CubeSign(internal val data: String, internal val comesFromTheSide: Boolean = false) {
    TICK("M20 52L42 74L82 28", comesFromTheSide = true),
    ASK("M32 34C32 10 70 10 70 34C70 50 50 50 50 64M50 82V83"),
    BANG("M50 14V58M50 80V81"),
    SLEEP("M28 24H72L28 76H72"),
    UP("M50 86V22M24 46L50 20L76 46"),
    ;

    internal val path: Path by lazy { PathParser().parsePathString(data).toPath() }
}

/**
 * How the cube stands at one moment.
 *
 * @param top how far the upper layer is turned, in degrees.
 * @param lift how far the upper layer is off the lower one, 1 being the height of a layer.
 * @param squash how much lower and wider the cube is.
 * @param dim how much of its colour is gone.
 * @param drawn how much of the [sign] is there.
 * @param sheets the heights of the pages between the layers.
 */
class CubePose(
    val top: Float = 0f,
    val bottom: Float = 0f,
    val lift: Float = 0f,
    val squash: Float = 0f,
    val topShift: Offset = Offset.Zero,
    val topAlpha: Float = 1f,
    val dim: Float = 0f,
    val sign: CubeSign? = null,
    val drawn: Float = 1f,
    val signAlpha: Float = 1f,
    val sheets: List<Float> = emptyList(),
)

/**
 * The movements that tell what is going on. Each starts and ends with the cube as in the logo.
 *
 * @param still the moment that says the most, for phones that ask for less movement.
 */
enum class CubeScene(internal val still: Float, internal val pose: (Float) -> CubePose) {

    /** It falls asleep until the connection is back. */
    OFFLINE(3f, { time ->
        val t = time % 7f
        val dim = part(t, 0.4f, 1.6f) - part(t, 5.9f, 6.5f)
        CubePose(
            top = 16 * dim,
            squash = dim * (0.05f + 0.025f * sin((t - 1.6f) * 2.2f)),
            dim = dim,
            sign = CubeSign.SLEEP.takeIf { dim > 0.6f },
            signAlpha = 0.35f + 0.65f * abs(sin((t - 1.6f) * 1.1f)),
        )
    }),

    /** The top looks around for what can't be found. */
    LOST(3f, { time ->
        val t = time % 4.6f
        CubePose(
            top = -90 * part(t, 0.4f, 0.95f) + 180 * part(t, 1.4f, 2.2f) - 90 * part(t, 3.5f, 4.1f),
            sign = CubeSign.ASK.takeIf { t > 2.2f && t < 3.6f },
            drawn = (t - 2.25f) / 0.3f,
            signAlpha = 1 - (t - 3.3f) / 0.25f,
        )
    }),

    /** The top is stuck. */
    BROKEN(2.8f, { time ->
        val t = time % 3.8f
        val shakes = (t > 0.6f && t < 0.95f) || (t > 1.7f && t < 2.2f)
        CubePose(
            top = 24 * (part(t, 0.3f, 0.6f) - part(t, 1f, 1.2f)) + 24 * (part(t, 1.45f, 1.7f) - part(t, 2.3f, 2.7f)) +
                if (shakes) 2.6f * sin(t * 60) else 0f,
            sign = CubeSign.BANG.takeIf { t > 1.7f && t < 3.4f },
            drawn = (t - 1.7f) / 0.2f,
            signAlpha = 1 - (t - 3.1f) / 0.25f,
        )
    }),

    /** Pages fall into it. */
    DOWNLOADING(1.9f, { time ->
        val t = time % 3.6f
        val sheets = if (t > 0.75f && t < 2.5f) {
            listOf(0.8f, 1.2f, 1.6f).filter { t > it }.mapIndexed { i, start ->
                val height = 1 - 0.95f * ((t - start) / 0.45f).coerceIn(0f, 1f).pow(2)
                maxOf(height - 0.05f, 0.03f + i * 0.05f)
            }
        } else {
            emptyList()
        }
        CubePose(
            lift = 0.95f * (part(t, 0.3f, 0.8f) - part(t, 2.2f, 2.55f)),
            squash = 0.05f * bump(t, 2.5f, 2.8f),
            sheets = sheets,
        )
    }),

    DONE(2.5f, { time ->
        val round = floor(time / 3.8f)
        val t = time - round * 3.8f
        CubePose(
            top = 90 * (round % 4) + 90 * part(t, 0.3f, 0.85f),
            bottom = 90 * (round % 4) + 90 * part(t, 0.95f, 1.5f),
            squash = 0.05f * bump(t, 1.5f, 1.8f),
            sign = CubeSign.TICK.takeIf { t > 1.5f && t < 3.4f },
            drawn = (t - 1.55f) / 0.35f,
            signAlpha = 1 - (t - 3.1f) / 0.25f,
        )
    }),

    /** The old top flies off and a new one lands. */
    UPDATE(2.5f, { time ->
        val t = time % 3.8f
        val isLeaving = t < 1.1f
        CubePose(
            topShift = Offset(
                0f,
                if (isLeaving) -70 * part(t, 0.4f, 1f) else -70 * (1 - ((t - 1.2f) / 0.4f).coerceIn(0f, 1f).pow(2)),
            ),
            topAlpha = if (isLeaving) 1 - (t - 0.65f) / 0.35f else (t - 1.2f) / 0.12f,
            squash = 0.08f * bump(t, 1.6f, 1.95f),
            sign = CubeSign.UP.takeIf { t > 1.2f && t < 3.4f },
            signAlpha = 1 - (t - 3.1f) / 0.25f,
        )
    }),
}

/** Plays the [scene] over and over, for as long as it is on screen. */
@Composable
fun CubeAnimation(scene: CubeScene, modifier: Modifier = Modifier) {
    var time by remember(scene) { mutableFloatStateOf(0f) }
    LaunchedEffect(scene) {
        if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) {
            time = scene.still
            return@LaunchedEffect
        }
        val start = withFrameNanos { it }
        while (true) withFrameNanos { time = (it - start) / 1e9f }
    }
    val palette = cubePalette()
    Canvas(modifier.aspectRatio(CUBE_WIDTH / CUBE_HEIGHT)) {
        val scale = min(size.width / CUBE_WIDTH, size.height / CUBE_HEIGHT)
        withTransform({
            scale(scale, scale, Offset.Zero)
            translate(-CUBE_LEFT, -CUBE_TOP)
        }) {
            drawPose(scene.pose(time), CubeSkin(palette.left, palette.onLeft, Purple, Color.White, inkOnLid = Ink))
        }
    }
}

/** The colours by where a side is, as the light doesn't turn with the cube. */
class CubeSkin(
    val left: Color,
    val onLeft: Color,
    val right: Color,
    val onRight: Color,
    val inkOnLid: Color,
    val changesAtOnce: Boolean = false,
) {
    companion object {
        /** On the purple of the app's icon. */
        val OnPurple = CubeSkin(Ink, Color.White, Color.White, Purple, inkOnLid = Ink, changesAtOnce = true)
    }
}

/** Draws the cube in the logo's space, where it is 172 wide and 196 high. */
fun DrawScope.drawPose(pose: CubePose, skin: CubeSkin) {
    withTransform({ scale(1 + pose.squash * 0.6f, 1 - pose.squash, Offset(100f, 192f)) }) {
        val top = pose.top / 90
        val bottom = pose.bottom / 90
        val up = pose.lift * LAYER_HEIGHT
        drawSides(1, bottom, 0f, pose, skin, 1f)
        val isOpen = up > 0.5f || pose.topAlpha < 1 || pose.topShift != Offset.Zero || abs((top - bottom) % 1f) > 0.005f
        if (isOpen) drawPath(lid(bottom, 74.1f, 101.4f), Shadow.dimmed(pose.dim))
        pose.sheets.forEach { height ->
            val sheet = lid(bottom, 59f, 100f - height * LAYER_HEIGHT)
            drawPath(sheet, Color.White)
            drawPath(sheet, Shadow, style = Stroke(1.5f, join = StrokeJoin.Round))
        }
        val alpha = pose.topAlpha.coerceIn(0f, 1f)
        if (alpha == 0f) return@withTransform
        withTransform({ translate(pose.topShift.x, pose.topShift.y - up) }) {
            drawSides(0, top, 0f, pose, skin, alpha)
            val lid = lid(top, 71.7f, 54f)
            val lilac = Lilac.dimmed(pose.dim)
            drawPath(lid, lilac, alpha)
            drawPath(lid, lilac, alpha, style = Stroke(4f, join = StrokeJoin.Round))
            pose.sign?.let { drawSign(it, top, pose, skin.inkOnLid, alpha) }
        }
    }
}

private fun DrawScope.drawSides(
    half: Int,
    turns: Float,
    y: Float,
    pose: CubePose,
    skin: CubeSkin,
    alpha: Float,
) {
    for (side in 0..<SIDES) {
        val from = corner(2f - side + turns, 79.67f, 54f + y)
        val to = corner(1f - side + turns, 79.67f, 54f + y)
        if (to.x - from.x < 0.5f) continue
        // 0 when the side faces right, 1 when it faces left
        val facing = 1f - side + turns
        val angle = (facing - 4 * floor((facing + 1.5f) / 4)).coerceIn(0f, 1f)
        val part = if (skin.changesAtOnce) ((angle - 0.44f) / 0.12f).coerceIn(0f, 1f) else angle
        val color = if (part < 0.5f) lerp(skin.right, Shadow, part * 2) else lerp(Shadow, skin.left, part * 2 - 1)
        val matrix = Matrix().apply {
            this[0, 0] = (to.x - from.x) / 100f
            this[0, 1] = (to.y - from.y) / 100f
            this[1, 1] = 0.92f
            this[3, 0] = from.x
            this[3, 1] = from.y
        }
        withTransform({ transform(matrix) }) {
            drawPath(BrandShapes.halves[half], color.dimmed(pose.dim), alpha)
            val edge = if (half == 0) 3.5f else 52f
            clipRect(3.5f, edge, 96.5f, edge + 44.5f) {
                withTransform({
                    translate(13f, 13f)
                    scale(0.74f, 0.74f, Offset.Zero)
                }) {
                    drawPath(BrandShapes.characters[side], lerp(skin.onRight, skin.onLeft, part), alpha)
                }
            }
        }
    }
}

private fun DrawScope.drawSign(sign: CubeSign, top: Float, pose: CubePose, color: Color, alpha: Float) {
    val drawn = pose.drawn.coerceIn(0f, 1f)
    val visible = pose.signAlpha.coerceIn(0f, 1f) * alpha
    if (drawn == 0f || visible == 0f) return
    // Lies flat on the lid, upright however often that was turned
    val angle = (top - round(top)) * PI.toFloat() / 2
    fun at(x: Float, y: Float): Offset {
        val turnedX = x * cos(angle) - y * sin(angle)
        val turnedY = x * sin(angle) + y * cos(angle)
        return Offset(100 + 39.84f * (turnedX - turnedY), 54 + 23f * (turnedX + turnedY))
    }
    val corner = at(-0.92f, 0f)
    val right = at(0f, -0.92f)
    val down = at(0f, 0.92f)
    val matrix = Matrix().apply {
        this[0, 0] = (right.x - corner.x) / 100f
        this[0, 1] = (right.y - corner.y) / 100f
        this[1, 0] = (down.x - corner.x) / 100f
        this[1, 1] = (down.y - corner.y) / 100f
        this[3, 0] = corner.x
        this[3, 1] = corner.y
    }
    withTransform({ transform(matrix) }) {
        val end = -10 + 120 * drawn
        clipRect(-10f, -10f, if (sign.comesFromTheSide) end else 110f, if (sign.comesFromTheSide) 110f else end) {
            drawPath(sign.path, color, visible, Stroke(13f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

private fun Color.dimmed(amount: Float) = lerp(this, Color(0xFF9A96A6), amount * 0.75f)

/** How far [time] is between [from] and [to], starting and ending gently. */
fun part(time: Float, from: Float, to: Float): Float {
    val x = ((time - from) / (to - from)).coerceIn(0f, 1f)
    return if (x < 0.5f) 4 * x * x * x else 1 - (-2 * x + 2).pow(3) / 2
}

/** Up and down again between [from] and [to]. */
fun bump(time: Float, from: Float, to: Float): Float {
    return if (time > from && time < to) sin(PI.toFloat() * (time - from) / (to - from)) else 0f
}

private const val LAYER_HEIGHT = 46f
