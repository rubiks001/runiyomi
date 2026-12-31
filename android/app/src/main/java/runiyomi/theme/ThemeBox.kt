package runiyomi.theme

import android.app.Activity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** The box holds the moon by day and the sun by night. Opening it lets the night out, or takes it back in. */
@Composable
fun ThemeBox() {
    val activity = LocalContext.current as? Activity ?: return
    val isDark = isSystemInDarkTheme()
    val label = stringResource(if (isDark) MR.strings.action_switch_to_light else MR.strings.action_switch_to_dark)
    var center by remember { mutableStateOf(Offset.Zero) }
    IconButton(
        onClick = { InkTransition.switchTheme(activity, toDark = !isDark, from = center) },
        modifier = Modifier
            .semantics { contentDescription = label }
            .onGloballyPositioned { center = it.boundsInWindow().center },
    ) {
        Canvas(Modifier.size(26.dp)) { drawBox(isDark) }
    }
}

private fun DrawScope.drawBox(isDark: Boolean) {
    scale(size.width / 48f, Offset.Zero) {
        drawPath(LidShape, Lilac)
        drawPath(LidShape, Lilac, style = Stroke(4f, join = StrokeJoin.Round))
        drawRoundRect(Purple, Offset(4f, 18f), Size(40f, 28f), CornerRadius(4f))
        withTransform({ translate(24f, 32f) }) {
            if (isDark) {
                drawCircle(Color.White, 5f, Offset.Zero)
                repeat(8) {
                    rotate(45f * it, Offset.Zero) {
                        drawLine(Color.White, Offset(0f, -11f), Offset(0f, -8f), 2.4f, StrokeCap.Round)
                    }
                }
            } else {
                drawPath(MoonShape, Color.White)
            }
        }
    }
}

private val LidShape by lazy { PathParser().parsePathString("M11 6H37L43 16H5Z").toPath() }
private val MoonShape by lazy {
    PathParser().parsePathString("M2.5 -9A9.5 9.5 0 1 0 9 3.5A8 8 0 0 1 2.5 -9Z").toPath()
}
private val Purple = Color(0xFF7C3AED)
private val Lilac = Color(0xFFCDB8FF)
