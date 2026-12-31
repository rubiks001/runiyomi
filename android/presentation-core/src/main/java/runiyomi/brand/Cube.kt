package runiyomi.brand

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.R
import tachiyomi.presentation.core.i18n.stringResource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** The cube's two layers, in quarter turns. The name can be read when both are the same. */
class CubeState(top: Int = 0, bottom: Int = 0) {

    internal val top = Animatable(top.toFloat())
    internal val bottom = Animatable(bottom.toFloat())
    internal val height = Animatable(1f)

    suspend fun turnTop() = turn(top)

    /** The top turns, the name breaks, the bottom follows and it reads again. */
    suspend fun turnBoth() {
        turn(top)
        turn(bottom)
    }

    private suspend fun turn(layer: Animatable<Float, *>) {
        layer.animateTo(layer.targetValue + 1f, tween(TURN_MILLIS, easing = TurnEasing))
        // A small squash as it lands
        height.animateTo(0.94f, tween(LAND_MILLIS))
        height.animateTo(1f, tween(LAND_MILLIS))
    }
}

/** For waits without a known end. It only appears when the wait is long enough to notice. */
@Composable
fun TurningCube(modifier: Modifier = Modifier) {
    val state = remember { CubeState() }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(state) {
        delay(SHOW_AFTER_MILLIS)
        visible = true
        // Phones that ask for less movement get the cube without turns
        if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        while (true) {
            state.turnBoth()
            delay(REST_MILLIS)
        }
    }
    val palette = cubePalette()
    Canvas(
        modifier
            .height(64.dp)
            .aspectRatio(CUBE_WIDTH / CUBE_HEIGHT)
            .progressSemantics(),
    ) {
        if (visible) drawCube(state, palette)
    }
}

/** The cube on its own. Tapping it turns it: both layers, or only the top one when the name is broken. */
@Composable
fun RuniyomiCube(
    modifier: Modifier = Modifier,
    state: CubeState = remember { CubeState() },
) {
    val scope = rememberCoroutineScope()
    val palette = cubePalette()
    Canvas(
        modifier
            .aspectRatio(CUBE_WIDTH / CUBE_HEIGHT)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = stringResource(MR.strings.action_turn_cube),
                role = Role.Image,
            ) {
                if (state.top.isRunning || state.bottom.isRunning || state.height.isRunning) return@clickable
                val isBroken = (state.top.value - state.bottom.value) % SIDES != 0f
                scope.launch { if (isBroken) state.turnTop() else state.turnBoth() }
            },
    ) {
        drawCube(state, palette)
    }
}

/** The full logo, with the cube and the name spaced as in the brand's files. */
@Composable
fun RuniyomiLogo(modifier: Modifier = Modifier) {
    val state = remember { CubeState() }
    val palette = cubePalette()
    val nameColor = palette.name
    Canvas(
        modifier
            .aspectRatio(LOGO_WIDTH / CUBE_HEIGHT)
            .semantics { contentDescription = "Runiyomi" },
    ) {
        val scale = size.width / LOGO_WIDTH
        withTransform({
            scale(scale, scale, Offset.Zero)
            translate(-CUBE_LEFT, -CUBE_TOP)
        }) {
            drawCubeShapes(state, palette)
            withTransform({
                translate(212f, 31.6f)
                scale(0.95f, 0.95f, Offset.Zero)
            }) {
                drawPath(BrandShapes.name, nameColor, style = Stroke(22f))
            }
        }
    }
}

/** Rubiks signs the work quietly. */
@Composable
fun MadeByRubiks(modifier: Modifier = Modifier) {
    val isDark = isDarkSurface()
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Image(
            painter = painterResource(if (isDark) R.drawable.rubiks_logo_light else R.drawable.rubiks_logo),
            contentDescription = null,
            modifier = Modifier.height(32.dp),
        )
        Text(
            text = "MADE BY RUBIKS",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontFamily = RubiksMono,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            letterSpacing = 0.2.em,
        )
    }
}

/** The colours of the sides for the background they're on. They never follow the chosen theme. */
internal class CubePalette(val left: Color, val onLeft: Color, val name: Color) {
    companion object {
        private val onLight = CubePalette(Ink, Color.White, Ink)
        private val onDark = CubePalette(Color.White, Ink, Color.White)

        fun on(isDark: Boolean) = if (isDark) onDark else onLight
    }
}

@Composable
private fun isDarkSurface() = MaterialTheme.colorScheme.surface.luminance() < 0.5f

@Composable
internal fun cubePalette(): CubePalette = CubePalette.on(isDarkSurface())

private fun DrawScope.drawCube(state: CubeState, palette: CubePalette) {
    val scale = min(size.width / CUBE_WIDTH, size.height / CUBE_HEIGHT)
    withTransform({
        scale(scale, scale, Offset.Zero)
        translate(-CUBE_LEFT, -CUBE_TOP)
    }) {
        drawCubeShapes(state, palette)
    }
}

private fun DrawScope.drawCubeShapes(state: CubeState, palette: CubePalette) {
    val top = state.top.value
    val bottom = state.bottom.value
    val height = state.height.value
    withTransform({ scale(2f - height, height, Offset(100f, 192f)) }) {
        drawLayer(1, bottom, palette)
        // The lower layer shows between the corners while the upper one is on its way
        if ((top - bottom) % 1f != 0f) drawPath(lid(bottom, 74.1f, 101.4f), Shadow)
        drawLayer(0, top, palette)
        val lid = lid(top, 71.7f, 54f)
        drawPath(lid, Lilac)
        drawPath(lid, Lilac, style = Stroke(4f, join = StrokeJoin.Round))
    }
}

/** Draws the sides that face the viewer. Seen from above, the corners move along a flattened circle. */
private fun DrawScope.drawLayer(half: Int, turns: Float, palette: CubePalette) {
    for (side in 0..<SIDES) {
        val from = corner(2f - side + turns, 79.67f, 54f)
        val to = corner(1f - side + turns, 79.67f, 54f)
        if (to.x - from.x < 0.5f) continue
        val isLeft = side % 2 == 0
        val matrix = Matrix().apply {
            this[0, 0] = (to.x - from.x) / 100f
            this[0, 1] = (to.y - from.y) / 100f
            this[1, 1] = 0.92f
            this[3, 0] = from.x
            this[3, 1] = from.y
        }
        withTransform({ transform(matrix) }) {
            drawPath(BrandShapes.halves[half], if (isLeft) palette.left else Purple, style = Fill)
            val edge = if (half == 0) 3.5f else 52f
            clipRect(3.5f, edge, 96.5f, edge + 44.5f) {
                withTransform({
                    translate(13f, 13f)
                    scale(0.74f, 0.74f, Offset.Zero)
                }) {
                    drawPath(BrandShapes.characters[side], if (isLeft) palette.onLeft else Color.White)
                }
            }
        }
    }
}

internal fun corner(quarters: Float, radius: Float, y: Float): Offset {
    val angle = quarters * PI.toFloat() / 2f
    return Offset(100f + radius * cos(angle), y + radius * 0.5774f * sin(angle))
}

internal fun lid(turns: Float, radius: Float, y: Float) = Path().apply {
    for (side in 0..<SIDES) {
        val (cornerX, cornerY) = corner(side + turns, radius, y)
        if (side == 0) moveTo(cornerX, cornerY) else lineTo(cornerX, cornerY)
    }
    close()
}

internal val Ink = Color(0xFF111111)
internal val Purple = Color(0xFF7C3AED)
internal val Lilac = Color(0xFFCDB8FF)
internal val Shadow = Color(0xFF4C1D95)

private val TurnEasing = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)

internal const val SIDES = 4
internal const val CUBE_LEFT = 14f
internal const val CUBE_TOP = 2f
internal const val CUBE_WIDTH = 172f
internal const val CUBE_HEIGHT = 196f
private const val LOGO_WIDTH = 716f
private const val TURN_MILLIS = 600
private const val LAND_MILLIS = 110
private const val REST_MILLIS = 1000L
private const val SHOW_AFTER_MILLIS = 200L
