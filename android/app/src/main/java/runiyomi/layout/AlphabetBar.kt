package runiyomi.layout

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.text.Normalizer
import kotlin.math.roundToInt
import mihon.app.di.appGraph
import tachiyomi.core.common.util.lang.compareToWithCollator
import tachiyomi.presentation.core.util.collectAsState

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
    return marks.takeIf { it.size >= MIN_LETTERS && it.isAlphabetical() }.orEmpty()
}

/**
 * Forwards or backwards. The library is sorted by the rules of the phone's language and local folders by the plain
 * characters, which puts some scripts in another order.
 */
private fun List<LetterMark>.isAlphabetical(): Boolean {
    val letters = map { it.letter }.filter { it != OTHER }
    return listOf<Comparator<String>>(naturalOrder(), Comparator(String::compareToWithCollator)).any { order ->
        val steps = letters.zipWithNext(order::compare)
        steps.all { it <= 0 } || steps.all { it >= 0 }
    }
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

internal val AlphabetBarWidth = 22.dp

/** How much narrower a list gets for the letters. Their own room is partly the margin that is there anyway. */
internal val AlphabetBarRoom = 16.dp

/** Whether the user wants letters where a list is sorted by title. */
@Composable
internal fun showsLetters(): Boolean {
    val context = LocalContext.current
    val isOn by remember { context.appGraph.uiPreferences.sideLetters }.collectAsState()
    return isOn
}

/**
 * The letters along the edge. They make room for the finger, and the one it is at is shown larger. How they do that is up
 * to the layout, see [LetterMotion].
 *
 * @param currentIndex the title at the top of the page, to mark its letter.
 * @param isScrolling by hand. Until then the letter that was picked stays marked, even if the page is too short for it.
 * @param isOnCovers without room of their own, the letters need something behind them to be read.
 */
@Composable
internal fun AlphabetBar(
    marks: List<LetterMark>,
    currentIndex: () -> Int,
    isScrolling: () -> Boolean,
    onLetter: (LetterMark) -> Unit,
    modifier: Modifier = Modifier,
    isOnCovers: Boolean = false,
) {
    val layout = LocalAppLayout.current
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
    val currentOnLetter by rememberUpdatedState(onLetter)
    val currentIsScrolling by rememberUpdatedState(isScrolling)

    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
        val shown = remember(marks, maxHeight) { marks.thinOut((maxHeight / 17.dp).toInt()) }
        if (shown.isEmpty()) return@BoxWithConstraints
        val rowHeight = minOf(maxHeight / shown.size, 24.dp)

        var isTouched by remember { mutableStateOf(false) }
        // In rows from the top
        var finger by remember { mutableFloatStateOf(0f) }
        var chosen by remember(shown) { mutableIntStateOf(-1) }
        val wave = animateFloatAsState(
            targetValue = if (isTouched) 1f else 0f,
            animationSpec = spring(layout.letterDamping, Spring.StiffnessMediumLow),
            label = "wave",
        )
        LaunchedEffect(shown) { snapshotFlow { currentIsScrolling() }.collect { if (it && !isTouched) chosen = -1 } }
        val current = shown.indexOfLast { it.index <= currentIndex() }.coerceAtLeast(0)

        // Behind the letters, as it can be as wide as the page
        if (wave.value > 0.01f && chosen in shown.indices) {
            val top = (maxHeight - rowHeight * shown.size) / 2
            ChosenLetter(
                layout = layout,
                letter = shown[chosen].letter,
                index = chosen,
                y = { top.toPx() + finger * rowHeight.toPx() },
                appear = { wave.value },
            )
        }

        Column(
            modifier = Modifier
                .width(AlphabetBarWidth)
                .height(rowHeight * shown.size)
                .then(
                    if (isOnCovers) Modifier.background(colors.background.copy(alpha = 0.85f), CircleShape) else Modifier,
                )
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
            shown.forEachIndexed { index, letter ->
                val isCurrent = index == if (chosen >= 0) chosen else current
                val motion = { layout.letterMotion(index + 0.5f - finger, wave.value) }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .width(AlphabetBarWidth)
                        .graphicsLayer {
                            val now = motion()
                            translationX = -direction * now.away.toPx()
                            scaleX = now.scale
                            scaleY = now.scale
                            rotationZ = direction * now.turn
                            alpha = now.alpha
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    val shape = layout.letterShape
                    // The letter is over a cover while it makes room
                    Box(
                        Modifier
                            .size(18.dp)
                            .graphicsLayer { alpha = (motion().away / 18.dp).coerceIn(0f, 0.9f) }
                            .background(colors.background, shape),
                    )
                    val pop by animateFloatAsState(if (isCurrent) 1f else 0f, label = "current")
                    val mark = if (layout == AppLayout.PANELS) colors.ink else colors.primaryContainer
                    Box(
                        Modifier
                            .size(17.dp)
                            .graphicsLayer {
                                alpha = pop
                                scaleX = 0.5f + 0.5f * pop
                                scaleY = 0.5f + 0.5f * pop
                            }
                            .background(mark, shape),
                    )
                    Text(
                        text = letter.letter,
                        color = when {
                            !isCurrent -> colors.onSurfaceVariant
                            layout == AppLayout.PANELS -> colors.onInk
                            else -> colors.onPrimaryContainer
                        },
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
