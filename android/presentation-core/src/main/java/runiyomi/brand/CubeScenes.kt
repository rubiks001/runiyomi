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
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin

/** What appears on top of the cube. */
enum class CubeSign(
    internal val data: String,
    internal val comesFromTheSide: Boolean = false,
    internal val isFilled: Boolean = false,
) {
    TICK("M20 52L42 74L82 28", comesFromTheSide = true),
    ASK("M32 34C32 10 70 10 70 34C70 50 50 50 50 64M50 82V83"),
    BANG("M50 14V58M50 80V81"),
    SLEEP("M28 24H72L28 76H72"),
    UP("M50 86V22M24 46L50 20L76 46"),
    RIBBON("M32 16H68V84L50 68L32 84Z", isFilled = true),
    PLAY("M34 20L78 50L34 80Z"),
    GRID("M22 22H42V42H22ZM58 22H78V42H58ZM22 58H42V78H22ZM58 58H78V78H58Z"),
    LIST("M20 26H80M20 50H80M20 74H80"),
    COVER("M30 16H70V84H30Z"),
    CROP("M14 38V14H38M62 14H86V38M86 62V86H62M38 86H14V62"),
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
 * @param shift how far the whole cube is from its place.
 * @param topRoll how many characters the sides of the upper layer went up.
 * @param isFromTheLeft whether the next character comes from the left, as the next page of a manga does.
 * @param flying a page that left the cube.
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
    val shift: Offset = Offset.Zero,
    val zoom: Float = 1f,
    val topRoll: Float = 0f,
    val bottomRoll: Float = 0f,
    val isFromTheLeft: Boolean = false,
    val flying: FlyingPage? = null,
)

/** A page outside of the cube, [turn] being in degrees. */
class FlyingPage(val shift: Offset, val turn: Float, val alpha: Float)

/**
 * The movements that tell what is going on. Each starts and ends with the cube as in the logo.
 *
 * @param seconds how long it takes until it starts again.
 * @param still the moment that says the most, for phones that ask for less movement.
 */
enum class CubeScene(
    val seconds: Float,
    internal val still: Float,
    private val pose: (t: Float, run: Int) -> CubePose,
) {

    /** It falls asleep until the connection is back. */
    OFFLINE(7f, 3f, { t, _ ->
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
    LOST(4.6f, 3f, { t, _ ->
        CubePose(
            top = -90 * part(t, 0.4f, 0.95f) + 180 * part(t, 1.4f, 2.2f) - 90 * part(t, 3.5f, 4.1f),
            sign = CubeSign.ASK.takeIf { t > 2.2f && t < 3.6f },
            drawn = (t - 2.25f) / 0.3f,
            signAlpha = 1 - (t - 3.3f) / 0.25f,
        )
    }),

    /** The top is stuck. */
    BROKEN(3.8f, 2.8f, { t, _ ->
        val shakes = (t > 0.6f && t < 0.95f) || (t > 1.7f && t < 2.2f)
        CubePose(
            top = 24 * (part(t, 0.3f, 0.6f) - part(t, 1f, 1.2f)) + 24 * (part(t, 1.45f, 1.7f) - part(t, 2.3f, 2.7f)) +
                if (shakes) 2.6f * sin(t * 60) else 0f,
            sign = CubeSign.BANG.takeIf { t > 1.7f && t < 3.4f },
            drawn = (t - 1.7f) / 0.2f,
            signAlpha = 1 - (t - 3.1f) / 0.25f,
        )
    }),

    /** The top drifts away without its colour, nearly makes it back and drifts off again. */
    DISCONNECTED(6.6f, 4.2f, { t, _ ->
        val away = part(t, 0.4f, 1.3f) - 0.6f * part(t, 2f, 2.6f) + 0.6f * part(t, 2.65f, 3.4f) - part(t, 5f, 5.8f)
        CubePose(
            top = 10 * away,
            topShift = Offset(44 * away, (-22 + 4 * sin(t * 2.4f)) * away),
            dim = part(t, 0.5f, 1.4f) - part(t, 5.3f, 6.1f),
            squash = 0.04f * bump(t, 5.75f, 6.1f),
        )
    }),

    /** Pages fall into it. */
    DOWNLOADING(3.6f, 1.9f, { t, _ ->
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

    DONE(3.8f, 2.5f, { t, run ->
        CubePose(
            top = 90 * (run % 4) + 90 * part(t, 0.3f, 0.85f),
            bottom = 90 * (run % 4) + 90 * part(t, 0.95f, 1.5f),
            squash = 0.05f * bump(t, 1.5f, 1.8f),
            sign = CubeSign.TICK.takeIf { t > 1.5f && t < 3.4f },
            drawn = (t - 1.55f) / 0.35f,
            signAlpha = 1 - (t - 3.1f) / 0.25f,
        )
    }),

    /** The old top flies off and a new one lands. */
    UPDATE(3.8f, 2.5f, { t, _ ->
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

    /** It turns the other way, so that the next characters come from the left. */
    PAGE_TURN(1.9f, 0f, { t, run ->
        val turned = -90 * (run % 4) - 90 * part(t, 0.8f, 1.7f)
        CubePose(top = turned, bottom = turned, isFromTheLeft = true)
    }),

    /** The characters go up the sides, as a chapter does that is read from top to bottom. */
    STRIP(1.5f, 0f, { t, run ->
        val gone = run % 4 + part(t, 0.4f, 1.3f)
        CubePose(topRoll = gone, bottomRoll = gone)
    }),

    /** A hop, and a bookmark is on top. */
    SAVED(3.4f, 1.6f, { t, _ ->
        CubePose(
            shift = Offset(0f, -16 * bump(t, 0.5f, 0.95f)),
            squash = 0.06f * bump(t, 0.35f, 0.55f) + 0.07f * bump(t, 0.93f, 1.2f),
            sign = CubeSign.RIBBON.takeIf { t > 0.7f && t < 3.1f },
            signAlpha = ((t - 0.7f) / 0.2f).coerceIn(0f, 1f) * (1 - ((t - 2.8f) / 0.25f).coerceIn(0f, 1f)),
        )
    }),

    /** Something inside pushes the lid up to be let out. */
    NEW_CHAPTER(3.4f, 1.6f, { t, _ ->
        CubePose(
            lift = 0.32f * bump(t, 0.4f, 0.95f) + 0.5f * bump(t, 1.1f, 2.1f),
            shift = Offset(0f, -5 * bump(t, 1.1f, 2.1f)),
            sheets = if (t > 1.15f && t < 2.05f) listOf(0.05f, 0.12f) else emptyList(),
            squash = 0.04f * bump(t, 2.1f, 2.4f),
        )
    }),

    /** Only the top goes round, once. */
    CHECKING(2.8f, 0f, { t, _ -> CubePose(top = 360 * part(t, 0.4f, 1.8f)) }),

    /** A look to one side, a look to the other, and back to rest. */
    NOTHING_NEW(3.8f, 2.1f, { t, _ ->
        CubePose(
            top = -20 * part(t, 0.5f, 0.95f) + 38 * part(t, 1.3f, 1.85f) - 18 * part(t, 2.3f, 2.8f),
            shift = Offset(0f, -4 * bump(t, 1.3f, 1.85f)),
        )
    }),

    /** The old top slides off to the side and a new one clicks on. */
    NEW_SOURCE(3.8f, 0f, { t, _ ->
        val back = 1 - part(t, 0.9f, 1.5f)
        val out = part(t, 0.2f, 0.6f) * back
        CubePose(
            topShift = Offset(95 * out, -46 * out),
            topAlpha = if (t < 0.75f) 1 - (t - 0.35f) / 0.25f else (t - 0.8f) / 0.2f,
            top = if (t > 0.75f) 90 * back else 0f,
            squash = 0.06f * bump(t, 1.5f, 1.8f),
        )
    }),

    /** Every turn has another way to show the library on top. */
    LAYOUT(1.4f, 0.4f, { t, run ->
        val turned = 90 * (run % 4) + 90 * part(t, 0.9f, 1.35f)
        CubePose(
            top = turned,
            bottom = turned,
            sign = listOf(CubeSign.GRID, CubeSign.LIST, CubeSign.COVER)[run % 3],
            signAlpha = min(t / 0.15f, 1 - (t - 0.85f) / 0.15f),
        )
    }),

    /** Crop marks appear and it grows to fill them. */
    CROP(3.6f, 1.8f, { t, _ ->
        CubePose(
            zoom = 1 + 0.16f * (part(t, 0.8f, 1.4f) - part(t, 2.6f, 3.1f)),
            sign = CubeSign.CROP.takeIf { t > 0.2f && t < 3.4f },
            signAlpha = min((t - 0.25f) / 0.2f, 1 - (t - 3.1f) / 0.25f),
        )
    }),

    /** The layers turn opposite ways and meet, as the app and the website that tracks the reading do. */
    SYNC(3.2f, 0f, { t, _ ->
        val turned = 360 * part(t, 0.4f, 1.9f)
        CubePose(top = turned, bottom = -turned, squash = 0.05f * bump(t, 1.9f, 2.2f))
    }),

    /** Grey and apart, it winds backwards until the colour is back. */
    RESTORE(4f, 0f, { t, _ ->
        val back = 1 - part(t, 0.9f, 2.2f)
        val gone = if (t < 0.9f) part(t, 0.2f, 0.7f) else back
        CubePose(
            top = if (t < 0.9f) 0f else -360 * (1 - back),
            lift = 0.5f * gone,
            dim = gone,
            squash = 0.05f * bump(t, 2.2f, 2.5f),
        )
    }),

    /** The lid snaps shut on the page, and it asks. */
    WARNING(3.6f, 2.2f, { t, _ ->
        CubePose(
            lift = 0.4f * (part(t, 0.4f, 0.8f) - ((t - 1.1f) / 0.1f).coerceIn(0f, 1f)),
            sheets = if (t > 0.5f && t < 1.2f) listOf(0.05f) else emptyList(),
            squash = 0.07f * bump(t, 1.18f, 1.5f),
            sign = CubeSign.ASK.takeIf { t > 1.25f && t < 3.2f },
            drawn = (t - 1.3f) / 0.3f,
            signAlpha = 1 - (t - 2.9f) / 0.25f,
        )
    }),

    /** The whole name in one spin. */
    FAST(2.8f, 0f, { t, _ ->
        CubePose(
            top = 360 * part(t, 0.3f, 1.5f),
            bottom = 360 * part(t, 0.42f, 1.62f),
            shift = Offset(-7 * bump(t, 0.3f, 1f) + 5 * bump(t, 1.4f, 1.8f), 0f),
            squash = 0.04f * bump(t, 1.6f, 1.85f),
        )
    }),

    /** Jumpy, like a flipbook. */
    VIDEO(3.2f, 0.9f, { t, _ ->
        val jump = if (t > 0.5f && t < 2.7f) listOf(0f, 7f, 0f, -7f)[(t / 0.16f).toInt() % 4] else 0f
        CubePose(
            top = jump,
            bottom = -jump,
            sign = CubeSign.PLAY.takeIf { t > 0.2f && t < 3f },
            signAlpha = min((t - 0.25f) / 0.15f, 1 - (t - 2.75f) / 0.2f),
        )
    }),

    /** The layers roll at their own speed and stop where they match. */
    SORT(3.4f, 0f, { t, _ ->
        CubePose(
            topRoll = 8 * part(t, 0.3f, 1.7f),
            bottomRoll = 12 * part(t, 0.3f, 2.4f),
            squash = 0.04f * bump(t, 2.35f, 2.65f),
        )
    }),

    /** The page flies out and winds back in. */
    TRASH(4.4f, 1.2f, { t, _ ->
        val away = part(t, 0.5f, 1.3f) - part(t, 2.2f, 3f)
        CubePose(
            top = if (t > 1.4f) -360 * part(t, 1.9f, 3f) else 0f,
            lift = 0.45f * (part(t, 0.2f, 0.5f) - part(t, 1f, 1.4f) + part(t, 1.8f, 2.2f) - part(t, 3f, 3.35f)),
            squash = 0.05f * bump(t, 3.3f, 3.6f),
            flying = FlyingPage(
                shift = Offset(118 * away, 60 * away - 60 * sin(PI.toFloat() * away)),
                turn = 200 * away,
                alpha = 1 - 0.35f * ((away - 0.8f) / 0.2f).coerceIn(0f, 1f),
            ).takeIf { t > 0.4f && t < 3.2f },
        )
    }),

    /** The lid is pushed down, but there are too many pages for it. */
    FULL(2.6f, 0f, { t, _ ->
        CubePose(
            lift = 0.55f - 0.2f * bump(t, 0.4f, 0.8f) - 0.2f * bump(t, 0.85f, 1.25f),
            sheets = listOf(0.02f, 0.09f, 0.16f, 0.23f),
            squash = 0.03f * bump(t, 0.5f, 0.75f) + 0.03f * bump(t, 0.95f, 1.2f),
        )
    }),
    ;

    /** How the cube stands [time] seconds after the start. */
    fun poseAt(time: Float): CubePose {
        val run = floor(time / seconds)
        return pose(time - run * seconds, run.toInt())
    }
}

/**
 * Plays the [scene] over and over, for as long as it is on screen.
 *
 * @param runs how often it plays before the cube stays as in the logo.
 * @param after for how many seconds nothing shows, for waits that are often too short to notice.
 * @param isOnDark whether it is on something dark, where that isn't up to the theme.
 */
@Composable
fun CubeAnimation(
    scene: CubeScene,
    modifier: Modifier = Modifier,
    runs: Int = Int.MAX_VALUE,
    after: Float = 0f,
    isOnDark: Boolean? = null,
) {
    var time by remember(scene) { mutableFloatStateOf(-after) }
    LaunchedEffect(scene) {
        if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) {
            delay((after * 1000).toLong())
            time = scene.still
            return@LaunchedEffect
        }
        val start = withFrameNanos { it }
        val end = runs * scene.seconds
        while (time < end) withFrameNanos { time = (it - start) / 1e9f - after }
        time = end
    }
    val palette = if (isOnDark == null) cubePalette() else CubePalette.on(isOnDark)
    Canvas(modifier.aspectRatio(CUBE_WIDTH / CUBE_HEIGHT)) {
        if (time < 0) return@Canvas
        val scale = min(size.width / CUBE_WIDTH, size.height / CUBE_HEIGHT)
        withTransform({
            scale(scale, scale, Offset.Zero)
            translate(-CUBE_LEFT, -CUBE_TOP)
        }) {
            drawPose(scene.poseAt(time), CubeSkin(palette.left, palette.onLeft, Purple, Color.White, inkOnLid = Ink))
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
    withTransform({
        translate(pose.shift.x, pose.shift.y)
        scale((1 + pose.squash * 0.6f) * pose.zoom, (1 - pose.squash) * pose.zoom, Offset(100f, 192f))
    }) {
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
        pose.flying?.let { page ->
            val sheet = lid(page.turn / 90, 59f, 100f - 0.12f * LAYER_HEIGHT)
            withTransform({ translate(page.shift.x, page.shift.y) }) {
                drawPath(sheet, Color.White, page.alpha)
                drawPath(sheet, Shadow, page.alpha, style = Stroke(1.5f, join = StrokeJoin.Round))
            }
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
                val rolled = if (half == 0) pose.topRoll else pose.bottomRoll
                val gone = floor(rolled)
                // The next one follows from below
                for (next in 0..if (rolled - gone > 0.001f) 1 else 0) {
                    val place = (side + gone.toInt() + next) % SIDES
                    withTransform({
                        translate(13f, 13f + 100 * (next - (rolled - gone)))
                        scale(0.74f, 0.74f, Offset.Zero)
                    }) {
                        // Swapped in twos, the name is still in order when they come from the left
                        val character = BrandShapes.characters[if (pose.isFromTheLeft) place xor 1 else place]
                        drawPath(character, lerp(skin.onRight, skin.onLeft, part), alpha)
                    }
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
            val ink = if (sign.isFilled) Purple else color
            if (sign.isFilled) drawPath(sign.path, ink, visible)
            drawPath(sign.path, ink, visible, Stroke(13f, cap = StrokeCap.Round, join = StrokeJoin.Round))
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
