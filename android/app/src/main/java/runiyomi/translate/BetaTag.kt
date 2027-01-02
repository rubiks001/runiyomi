package runiyomi.translate

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import eu.kanade.tachiyomi.util.system.animatorDurationScale
import kotlinx.coroutines.delay
import runiyomi.layout.forText
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

private val Front = Color(0xFF7C3AED)
private val Dark = Color(0xFF14101F)
private val Height = 24.dp
private val Turn = CubicBezierEasing(0.6f, 0f, 0.2f, 1f)

/** What the tag says on its way, before it ends in the reader's own language. */
internal fun betaWords(own: String): List<String> = listOf("BETA", "ベータ", "베타", "БЕТА").filter { it != own } + own

/**
 * Says that translating is still being tried out. It translates itself: a side of the cube rolls up, and every side says it in
 * another language. Once when it appears, and again when it's tapped.
 */
@Composable
fun BetaTag(modifier: Modifier = Modifier) {
    val own = stringResource(MR.strings.beta)
    val words = remember(own) { betaWords(own) }
    val isStill = LocalContext.current.animatorDurationScale == 0f
    val roll = remember(own) { Animatable(if (isStill) words.lastIndex.toFloat() else 0f) }
    var turns by remember { mutableIntStateOf(0) }
    LaunchedEffect(own, turns) {
        if (isStill) return@LaunchedEffect
        if (turns > 0) roll.snapTo(0f)
        delay(450)
        for (side in 1..words.lastIndex) {
            roll.animateTo(side.toFloat(), tween(520, easing = Turn))
            delay(380)
        }
    }
    val height = Height.forText()
    Layout(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Dark)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { if (!roll.isRunning) turns++ }
            .clearAndSetSemantics { contentDescription = own },
        content = {
            words.forEachIndexed { side, word ->
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(height)
                        .widthIn(min = 46.dp)
                        // Where this side of the cube is: 0 in front, 1 underneath, -1 on top
                        .graphicsLayer {
                            val at = side - roll.value
                            alpha = if (at > -1f && at < 1f) 1f else 0f
                            translationY = at * size.height
                            rotationX = -90f * at
                            transformOrigin = TransformOrigin(0.5f, if (at > 0) 0f else 1f)
                            cameraDistance = 6f * density
                        }
                        .background(Front)
                        .drawWithContent {
                            drawContent()
                            // The further it is turned away, the less light falls on it
                            val at = side - roll.value
                            drawRect(if (at > 0) Dark else Color.White, alpha = (kotlin.math.abs(at) * 0.55f).coerceIn(0f, 0.55f))
                        }
                        .padding(horizontal = 8.dp),
                ) {
                    Text(word, color = Color.White, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.06.em, maxLines = 1, textAlign = TextAlign.Center)
                }
            }
        },
    ) { sides, constraints ->
        // As wide as the longest word, so nothing next to it moves
        val width = sides.maxOf { it.maxIntrinsicWidth(constraints.maxHeight) }.coerceIn(constraints.minWidth, constraints.maxWidth)
        val placed = sides.map { it.measure(constraints.copy(minWidth = width, maxWidth = width)) }
        layout(width, placed.maxOf { it.height }) { placed.forEach { it.place(0, 0) } }
    }
}
