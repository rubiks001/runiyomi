package runiyomi.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

enum class Side { LEFT, CENTER, RIGHT }

/** What the gestures on the video do. */
interface PlayerGestureListener {
    fun onTap()

    /** Whether tapping twice there does something. If not, a tap doesn't have to wait for a second one. */
    fun canDoubleTap(side: Side): Boolean

    /** Also called for every further tap on the same side soon after. */
    fun onDoubleTap(side: Side)

    fun canSwipe(side: Side): Boolean

    /** @param amount how far up, as a part of the screen's height. */
    fun onSwipe(side: Side, amount: Float)

    fun canSeek(): Boolean

    /** @param amount how far to the right since the start, as a part of the screen's width. */
    fun onSeek(amount: Float)

    /** The finger was lifted after [onSwipe] or [onSeek]. */
    fun onDragEnd(isCancelled: Boolean)

    /** @return whether holding does something. */
    fun onHold(): Boolean
    fun onHoldEnd()

    fun onPinch(isOpening: Boolean)
}

private enum class Kind { TAP, HOLD, SWIPE, SEEK, PINCH, NONE }

/**
 * Tells apart the gestures on the video. They have nothing to do with those for pages.
 *
 * @param scope where to wait for the second tap.
 */
internal suspend fun PointerInputScope.detectPlayerGestures(scope: CoroutineScope, listener: PlayerGestureListener) {
    var waitingTap: Job? = null
    var lastTap = 0L
    var lastSide: Side? = null
    // Until when another tap adds to the double tap before it
    var burstEnd = 0L

    awaitEachGesture {
        val down = awaitFirstDown()
        val start = down.position
        val side = sideOf(start.x / size.width)
        // Swipes from the edge open Android's own bars or go back
        val edge = EDGE.toPx()
        val isAtEdge = start.x < edge || start.x > size.width - edge || start.y < edge || start.y > size.height - edge

        val kind = try {
            withTimeout(viewConfiguration.longPressTimeoutMillis) {
                val swipes = listener.canSwipe(side.outer(start.x / size.width))
                awaitKind(down.id, start, isAtEdge, swipes, listener.canSeek())
            }
        } catch (_: PointerEventTimeoutCancellationException) {
            Kind.HOLD
        }

        when (kind) {
            Kind.TAP -> {
                val now = currentEvent.changes.firstOrNull()?.uptimeMillis ?: 0L
                when {
                    !listener.canDoubleTap(side) -> listener.onTap()
                    side == lastSide && now < burstEnd && side != Side.CENTER -> {
                        burstEnd = now + BURST_MILLIS
                        listener.onDoubleTap(side)
                    }
                    side == lastSide && now - lastTap < viewConfiguration.doubleTapTimeoutMillis -> {
                        waitingTap?.cancel()
                        burstEnd = now + BURST_MILLIS
                        lastTap = 0L
                        listener.onDoubleTap(side)
                    }
                    else -> {
                        lastTap = now
                        waitingTap?.cancel()
                        waitingTap = scope.launch {
                            delay(viewConfiguration.doubleTapTimeoutMillis)
                            listener.onTap()
                        }
                    }
                }
                lastSide = side
            }
            Kind.HOLD -> {
                val isHeld = listener.onHold()
                try {
                    awaitAllUp()
                } finally {
                    if (isHeld) listener.onHoldEnd()
                }
            }
            Kind.SWIPE, Kind.SEEK -> {
                val outer = side.outer(start.x / size.width)
                var last = currentEvent.changes.firstOrNull { it.id == down.id }?.position ?: start
                val origin = last
                var isDone = false
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (kind == Kind.SWIPE) {
                            listener.onSwipe(outer, (last.y - change.position.y) / size.height)
                        } else {
                            listener.onSeek((change.position.x - origin.x) / size.width)
                        }
                        last = change.position
                        change.consume()
                        if (!change.pressed) break
                    }
                    isDone = true
                } finally {
                    listener.onDragEnd(isCancelled = !isDone)
                }
                awaitAllUp()
            }
            Kind.PINCH -> {
                var zoom = 1f
                do {
                    val event = awaitPointerEvent()
                    zoom *= event.calculateZoom()
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
                if (zoom > 1.1f) listener.onPinch(isOpening = true)
                if (zoom < 0.9f) listener.onPinch(isOpening = false)
            }
            Kind.NONE -> awaitAllUp()
        }
    }
}

private val EDGE = 20.dp
private const val BURST_MILLIS = 700L

/** Tapping in the middle pauses, so each side has a bit more than a third. */
internal fun sideOf(x: Float) = when {
    x < 0.36f -> Side.LEFT
    x > 0.64f -> Side.RIGHT
    else -> Side.CENTER
}

/** Swipes have no middle. */
private fun Side.outer(x: Float) = if (this != Side.CENTER) this else if (x < 0.5f) Side.LEFT else Side.RIGHT

private suspend fun AwaitPointerEventScope.awaitKind(
    pointer: PointerId,
    start: Offset,
    isAtEdge: Boolean,
    canSwipe: Boolean,
    canSeek: Boolean,
): Kind {
    while (true) {
        val event = awaitPointerEvent()
        if (event.changes.count { it.pressed } > 1) return Kind.PINCH
        val change = event.changes.firstOrNull { it.id == pointer } ?: return Kind.NONE
        if (change.isConsumed) return Kind.NONE
        if (!change.pressed) return Kind.TAP
        val moved = change.position - start
        if (moved.getDistance() > viewConfiguration.touchSlop) {
            val isSideways = abs(moved.x) > abs(moved.y)
            return when {
                isAtEdge -> Kind.NONE
                isSideways -> if (canSeek) Kind.SEEK else Kind.NONE
                else -> if (canSwipe) Kind.SWIPE else Kind.NONE
            }
        }
    }
}

private suspend fun AwaitPointerEventScope.awaitAllUp() {
    while (currentEvent.changes.any { it.pressed }) {
        awaitPointerEvent().changes.forEach { if (it.positionChange() != Offset.Zero) it.consume() }
    }
}
