package runiyomi.saved

import kotlin.math.roundToInt

/** The part of an image to keep, as fractions of its width and height. */
data class CropArea(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
) {
    val isEverything: Boolean get() = this == CropArea()

    /** The same part of the image, once the image is turned a quarter to the right. */
    fun turnedRight() = CropArea(left = 1f - bottom, top = left, right = 1f - top, bottom = right)

    /**
     * Moves the sides or corner that [handle] holds, or the whole area.
     * It stays inside the image and never gets smaller than [minWidth] by [minHeight].
     */
    fun drag(handle: CropHandle, dx: Float, dy: Float, minWidth: Float, minHeight: Float): CropArea {
        if (handle == CropHandle.ALL) {
            val x = dx.coerceIn(-left, 1f - right)
            val y = dy.coerceIn(-top, 1f - bottom)
            return CropArea(left + x, top + y, right + x, bottom + y)
        }
        return CropArea(
            left = if (handle.left) (left + dx).coerceIn(0f, maxOf(0f, right - minWidth)) else left,
            top = if (handle.top) (top + dy).coerceIn(0f, maxOf(0f, bottom - minHeight)) else top,
            right = if (handle.right) (right + dx).coerceIn(minOf(1f, left + minWidth), 1f) else right,
            bottom = if (handle.bottom) (bottom + dy).coerceIn(minOf(1f, top + minHeight), 1f) else bottom,
        )
    }
}

enum class CropHandle(
    val left: Boolean = false,
    val top: Boolean = false,
    val right: Boolean = false,
    val bottom: Boolean = false,
) {
    LEFT(left = true),
    TOP(top = true),
    RIGHT(right = true),
    BOTTOM(bottom = true),
    TOP_LEFT(top = true, left = true),
    TOP_RIGHT(top = true, right = true),
    BOTTOM_LEFT(bottom = true, left = true),
    BOTTOM_RIGHT(bottom = true, right = true),
    ALL,
}

/** In pixels of the image as it is stored, before it's turned. */
data class PixelArea(val x: Int, val y: Int, val width: Int, val height: Int)

/**
 * @param quarterTurns to the right, from 0 to 3.
 * @param crop the part to keep of the image after turning it.
 */
data class PageEdit(val quarterTurns: Int = 0, val crop: CropArea = CropArea()) {

    val isUnchanged: Boolean get() = quarterTurns == 0 && crop.isEverything

    fun turnRight() = PageEdit((quarterTurns + 1) % 4, crop.turnedRight())

    fun turnLeft() = turnRight().turnRight().turnRight()

    /** Where the part to keep is in the stored image, which is [width] by [height] pixels. */
    fun toPixels(width: Int, height: Int): PixelArea {
        // Turning it the rest of the way round gives the area in the stored image
        var area = crop
        repeat((4 - quarterTurns) % 4) { area = area.turnedRight() }
        val x = (area.left * width).roundToInt().coerceIn(0, width - 1)
        val y = (area.top * height).roundToInt().coerceIn(0, height - 1)
        return PixelArea(
            x = x,
            y = y,
            width = ((area.right * width).roundToInt() - x).coerceIn(1, width - x),
            height = ((area.bottom * height).roundToInt() - y).coerceIn(1, height - y),
        )
    }
}
