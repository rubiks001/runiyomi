package tachiyomi.presentation.core.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * The handle of the other lists for one whose items all have their own height. How long the page is can't be known, so
 * it goes by the number of the item at the top.
 */
@Composable
fun StaggeredGridFastScroller(
    state: LazyStaggeredGridState,
    modifier: Modifier = Modifier,
    thumbAllowed: () -> Boolean = { true },
    topContentPadding: Dp = Dp.Hairline,
    bottomContentPadding: Dp = Dp.Hairline,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier) {
        content()

        val track = with(LocalDensity.current) {
            (maxHeight - topContentPadding - bottomContentPadding - ThumbLength).toPx()
        }
        val isNeeded by remember {
            derivedStateOf { state.layoutInfo.run { visibleItemsInfo.size < totalItemsCount } }
        }
        if (!isNeeded || !thumbAllowed() || track <= 0f) return@BoxWithConstraints

        val interactions = remember { MutableInteractionSource() }
        val isHeld by interactions.collectIsDraggedAsState()
        // From 0 to 1, and only while it's held. The list follows in steps, which the handle shouldn't
        var held by remember { mutableFloatStateOf(0f) }
        val alpha = remember { Animatable(0f) }
        val isVisible by remember { derivedStateOf { alpha.value > 0f } }
        LaunchedEffect(state.isScrollInProgress, isHeld) {
            if (state.isScrollInProgress || isHeld) {
                alpha.snapTo(1f)
            } else if (alpha.value > 0f) {
                delay(ScrollBarVisibilityDuration)
                alpha.animateTo(0f, ImmediateFadeOutAnimationSpec)
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset {
                    val part = if (isHeld) held else state.scrolledPart()
                    IntOffset(0, (topContentPadding.toPx() + track * part).roundToInt())
                }
                .then(
                    if (isVisible) {
                        Modifier
                            .draggable(
                                interactionSource = interactions,
                                orientation = Orientation.Vertical,
                                state = rememberDraggableState { delta ->
                                    held = (held + delta / track).coerceIn(0f, 1f)
                                    val last = state.layoutInfo.run { totalItemsCount - visibleItemsInfo.size }
                                    state.requestScrollToItem((held * last.coerceAtLeast(0)).roundToInt())
                                },
                                onDragStarted = { held = state.scrolledPart() },
                            )
                            .systemGestureExclusion()
                    } else {
                        Modifier
                    },
                )
                .height(ThumbLength)
                .scrollHandle(LocalHandleStyle.current, MaterialTheme.colorScheme.primary, isHeld) { alpha.value },
        )
    }
}

private fun LazyStaggeredGridState.scrolledPart(): Float {
    val info = layoutInfo
    val last = info.totalItemsCount - info.visibleItemsInfo.size
    return when {
        last <= 0 -> 0f
        !canScrollForward -> 1f
        else -> (firstVisibleItemIndex / last.toFloat()).coerceIn(0f, 1f)
    }
}
