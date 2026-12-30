package website.rubiks.runiyomi.app

import androidx.compose.foundation.gestures.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

class ZoomState {
    var scale by mutableFloatStateOf(1f); private set
    var offset by mutableStateOf(Offset.Zero); private set
    var size = IntSize.Zero

    /** Zooms so that the point under [center] stays where it is. */
    fun zoom(factor: Float, center: Offset, pan: Offset = Offset.Zero) {
        val next = (scale * factor).coerceIn(1f, MAX)
        val change = next / scale
        val fromMiddle = center - Offset(size.width / 2f, size.height / 2f)
        scale = next
        offset = limit(offset * change + fromMiddle * (1 - change) + pan)
    }

    /** Returns how far the page really moved, which is less than [by] at its edges. */
    fun pan(by: Offset): Offset {
        val before = offset
        offset = limit(offset + by)
        return offset - before
    }

    fun toggle(at: Offset) = if (scale > 1f) reset() else zoom(DOUBLE_TAP, at)

    fun reset() {
        scale = 1f
        offset = Offset.Zero
    }

    private fun limit(value: Offset): Offset {
        val x = size.width * (scale - 1) / 2
        val y = size.height * (scale - 1) / 2
        return Offset(value.x.coerceIn(-x, x), value.y.coerceIn(-y, y))
    }

    companion object {
        const val MAX = 5f
        const val DOUBLE_TAP = 2.5f
    }
}

fun Modifier.zoomed(zoom: ZoomState) = graphicsLayer {
    scaleX = zoom.scale
    scaleY = zoom.scale
    translationX = zoom.offset.x
    translationY = zoom.offset.y
}

/**
 * Pinch to zoom, and drag to look around while zoomed in. [pan] moves the page and returns true if
 * it used the drag; otherwise the drag is left for turning pages or scrolling.
 */
fun Modifier.zoomGestures(zoom: ZoomState, pan: (Offset) -> Boolean) = this
    .onSizeChanged { zoom.size = it }
    .semantics { stateDescription = "Zoom ${(zoom.scale * 100).roundToInt()}%" }
    .pointerInput(zoom) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var pinched = false
            var dragged = Offset.Zero
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.count { it.pressed && it.previousPressed } >= 2) {
                    pinched = true
                    zoom.zoom(event.calculateZoom(), event.calculateCentroid(useCurrent = false), event.calculatePan())
                } else if (!pinched && zoom.scale > 1f) {
                    val change = event.calculatePan()
                    dragged += change
                    // Small movements may still be a tap.
                    if (dragged.getDistance() > viewConfiguration.touchSlop && pan(change)) event.changes.forEach { it.consume() }
                }
                if (pinched) event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }
