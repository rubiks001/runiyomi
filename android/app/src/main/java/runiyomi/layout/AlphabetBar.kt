package runiyomi.layout

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.text.Normalizer
import kotlin.math.exp
import kotlin.math.roundToInt

/** @param index of the first title that starts with [letter]. */
internal data class LetterMark(val letter: String, val index: Int)

private const val MIN_TITLES = 10
private const val MIN_LETTERS = 3
private const val OTHER = "#"

/**
 * Where each letter starts. Empty if [titles] aren't in the order of the alphabet, or if there are so few that a bar
 * for them is of no use.
 */
internal fun findLetters(titles: List<String>): List<LetterMark> {
    if (titles.size < MIN_TITLES) return emptyList()
    val marks = mutableListOf<LetterMark>()
    titles.forEachIndexed { index, title ->
        val letter = firstLetter(title)
        when {
            letter == marks.lastOrNull()?.letter -> {}
            // Signs are only a group of their own at the start or the end, in between they belong to a letter
            letter == OTHER && index > 0 && titles.drop(index).any { firstLetter(it) != OTHER } -> {}
            marks.any { it.letter == letter } -> return emptyList()
            else -> marks += LetterMark(letter, index)
        }
    }
    return marks.takeIf { it.size >= MIN_LETTERS }.orEmpty()
}

private fun firstLetter(title: String): String {
    val first = Normalizer.normalize(title.trimStart(), Normalizer.Form.NFD).firstOrNull() ?: return OTHER
    return if (first.isLetter()) first.uppercase() else OTHER
}

/** At most [max] of them, spread evenly. */
internal fun List<LetterMark>.thinOut(max: Int): List<LetterMark> {
    if (size <= max || max < 2) return take(max.coerceAtLeast(0))
    return List(max) { this[(it * (size - 1f) / (max - 1)).roundToInt()] }.distinct()
}

private val BubbleShine = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.5f),
    0.5f to Color.Transparent,
    1f to Color.White.copy(alpha = 0.15f),
)

internal val AlphabetBarWidth = 22.dp

/**
 * The letters along the edge. They make room for the finger like a wave, and a bubble shows the one it is at.
 *
 * @param currentIndex the title at the top of the page, to mark its letter.
 * @param isScrolling by hand. Until then the letter that was picked stays marked, even if the page is too short for it.
 */
@Composable
internal fun AlphabetBar(
    marks: List<LetterMark>,
    currentIndex: () -> Int,
    isScrolling: () -> Boolean,
    onLetter: (LetterMark) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
    val currentOnLetter by rememberUpdatedState(onLetter)
    val currentIsScrolling by rememberUpdatedState(isScrolling)

    BoxWithConstraints(modifier.fillMaxHeight(), contentAlignment = Alignment.CenterEnd) {
        val shown = remember(marks, maxHeight) { marks.thinOut((maxHeight / 17.dp).toInt()) }
        if (shown.isEmpty()) return@BoxWithConstraints
        val rowHeight = minOf(maxHeight / shown.size, 24.dp)

        var isTouched by remember { mutableStateOf(false) }
        // In rows from the top
        var finger by remember { mutableFloatStateOf(0f) }
        var chosen by remember(shown) { mutableIntStateOf(-1) }
        val wave = animateFloatAsState(
            targetValue = if (isTouched) 1f else 0f,
            animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow),
            label = "wave",
        )
        LaunchedEffect(shown) { snapshotFlow { currentIsScrolling() }.collect { if (it && !isTouched) chosen = -1 } }
        val current = shown.indexOfLast { it.index <= currentIndex() }.coerceAtLeast(0)

        Column(
            modifier = Modifier
                .width(AlphabetBarWidth)
                .height(rowHeight * shown.size)
                .systemGestureExclusion()
                .clearAndSetSemantics {}
                .pointerInput(shown) {
                    val row = size.height / shown.size.toFloat()
                    fun moveTo(y: Float) {
                        finger = (y / row).coerceIn(0f, shown.size.toFloat())
                        val index = finger.toInt().coerceIn(0, shown.lastIndex)
                        if (index == chosen) return
                        chosen = index
                        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        currentOnLetter(shown[index])
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        chosen = -1
                        isTouched = true
                        moveTo(down.position.y)
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            if (change.positionChanged()) moveTo(change.position.y)
                            change.consume()
                        }
                        isTouched = false
                    }
                },
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            shown.forEachIndexed { index, mark ->
                val isCurrent = index == if (chosen >= 0) chosen else current
                val bulge = {
                    val distance = index + 0.5f - finger
                    wave.value * exp(-distance * distance / 7f)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .width(AlphabetBarWidth)
                        .graphicsLayer {
                            val bulge = bulge()
                            translationX = -direction * bulge * 46.dp.toPx()
                            scaleX = 1f + bulge * 0.9f
                            scaleY = 1f + bulge * 0.9f
                            transformOrigin = TransformOrigin(0.5f, 0.5f)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    // The letter is over a cover while it makes room
                    Box(
                        Modifier
                            .size(18.dp)
                            .graphicsLayer { alpha = (bulge() * 2.5f).coerceIn(0f, 0.88f) }
                            .background(colors.background, CircleShape),
                    )
                    val pop by animateFloatAsState(if (isCurrent) 1f else 0f, label = "current")
                    Box(
                        Modifier
                            .size(17.dp)
                            .graphicsLayer {
                                alpha = pop
                                scaleX = 0.5f + 0.5f * pop
                                scaleY = 0.5f + 0.5f * pop
                            }
                            .background(colors.primaryContainer, CircleShape),
                    )
                    Text(
                        text = mark.letter,
                        color = if (isCurrent) colors.onPrimaryContainer else colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                    )
                }
            }
        }

        if (wave.value > 0.01f && chosen in shown.indices) {
            val top = (maxHeight - rowHeight * shown.size) / 2
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(0, (top.toPx() + finger * rowHeight.toPx() - 32.dp.toPx()).roundToInt()) }
                    .padding(end = 96.dp)
                    .graphicsLayer {
                        val scale = wave.value.coerceAtLeast(0f)
                        alpha = scale.coerceAtMost(1f)
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(if (direction > 0) 1f else 0f, 0.5f)
                    }
                    .size(64.dp)
                    .floating(CircleShape, colors.background.luminance() < 0.5f) { wave.value }
                    .background(colors.primaryContainer, CircleShape)
                    .background(BubbleShine, CircleShape)
                    .border(1.dp, BubbleShine, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = shown[chosen].letter,
                    color = colors.onPrimaryContainer,
                    style = MaterialTheme.typography.headlineMedium,
                    maxLines = 1,
                )
            }
        }
    }
}
