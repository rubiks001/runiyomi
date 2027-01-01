package runiyomi.brand

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * A row of cubes to rate something with. They take on their colours and hop one after the other.
 *
 * @param value how many are chosen, or 0.
 * @param label what a screen reader says for a number of cubes.
 */
@Composable
fun CubeRating(
    value: Int,
    onChange: (Int) -> Unit,
    label: @Composable (Int) -> String,
    modifier: Modifier = Modifier,
    max: Int = 5,
) {
    val palette = cubePalette()
    val skin = CubeSkin(palette.left, palette.onLeft, Purple, Color.White, inkOnLid = Ink)
    Row(modifier.widthIn(max = 340.dp).fillMaxWidth().selectableGroup()) {
        for (number in 1..max) {
            val isOn = number <= value
            val colour = remember { Animatable(if (isOn) 1f else 0f) }
            val hop = remember { Animatable(1f) }
            val name = label(number)
            LaunchedEffect(isOn) {
                if (!isOn) return@LaunchedEffect colour.animateTo(0f, tween(160)).let { }
                if (colour.value == 1f) return@LaunchedEffect
                delay((number - 1) * 55L)
                hop.snapTo(0f)
                colour.animateTo(1f, tween(140))
                hop.animateTo(1f, tween(320))
            }
            Canvas(
                Modifier
                    .weight(1f)
                    .selectable(selected = number == value, role = Role.RadioButton, onClick = { onChange(number) })
                    .padding(horizontal = 5.dp, vertical = 10.dp)
                    .align(Alignment.CenterVertically)
                    .aspectRatio(CUBE_WIDTH / CUBE_HEIGHT)
                    .alpha(0.45f + 0.55f * colour.value)
                    .semantics { contentDescription = name },
            ) {
                val scale = min(size.width / CUBE_WIDTH, size.height / CUBE_HEIGHT)
                withTransform({
                    scale(scale, scale, Offset.Zero)
                    translate(-CUBE_LEFT, -CUBE_TOP)
                }) {
                    val up = sin(hop.value * PI.toFloat())
                    drawPose(CubePose(shift = Offset(0f, -16 * up), dim = 1 - colour.value), skin)
                }
            }
        }
    }
}
