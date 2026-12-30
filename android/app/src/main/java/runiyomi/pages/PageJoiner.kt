package runiyomi.pages

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import androidx.core.graphics.applyCanvas
import androidx.core.graphics.createBitmap
import okio.Buffer
import tachiyomi.decoder.ImageDecoder
import java.io.IOException
import java.io.InputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Where each page goes in an image of [width] by [height]. */
data class JoinPlan(val width: Int, val height: Int, val places: List<Place>) {

    data class Place(val left: Int, val top: Int, val right: Int, val bottom: Int)

    companion object {
        /** Pages get the same height next to each other and the same width on top of each other, without a gap. */
        fun of(sizes: List<Pair<Int, Int>>, layout: JoinLayout, maxPixels: Long, maxSide: Int): JoinPlan {
            val isStacked = layout == JoinLayout.STACKED
            // Across is the side the pages share, along is the one that adds up
            val across = sizes.maxOf { (width, height) -> if (isStacked) width else height }.toDouble()
            val lengths = sizes.map { (width, height) -> if (isStacked) across * height / width else across * width / height }
            val along = lengths.sum()
            val scale = min(1.0, min(sqrt(maxPixels / (across * along)), maxSide / max(across, along)))

            val side = max(1, (across * scale).roundToInt())
            // Rounding the borders rather than the lengths leaves no line between two pages
            val ends = lengths.runningFold(0.0) { end, length -> end + length }.map { (it * scale).roundToInt() }
            val total = max(sizes.size, ends.last())
            val spans = ends.zipWithNext().let { if (layout == JoinLayout.RIGHT_FIRST) it.map { (a, b) -> total - b to total - a } else it }
            return JoinPlan(
                width = if (isStacked) side else total,
                height = if (isStacked) total else side,
                places = spans.map { (start, end) ->
                    if (isStacked) Place(0, start, side, end) else Place(start, 0, end, side)
                },
            )
        }
    }
}

/** Puts several pages together in one image. */
object PageJoiner {

    class Joined(val image: Buffer, val plan: JoinPlan)

    /** One at a time, as every page needs a lot of memory until it's compressed again. */
    @Synchronized
    fun join(pages: List<() -> InputStream>, layout: JoinLayout, cropBorders: Boolean = false): Joined {
        val decoders = mutableListOf<ImageDecoder>()
        try {
            pages.mapTo(decoders) { open ->
                open().use { ImageDecoder.newInstance(it, cropBorders) }
                    ?.takeIf { it.width > 0 && it.height > 0 }
                    ?: throw IOException("Can't read this image")
            }
            val maxPixels = Runtime.getRuntime().maxMemory() / 4 / BYTES_PER_PIXEL
            val plan = JoinPlan.of(decoders.map { it.width to it.height }, layout, maxPixels, MAX_SIDE)
            val result = createBitmap(plan.width, plan.height)
            try {
                val paint = Paint(Paint.FILTER_BITMAP_FLAG)
                result.applyCanvas {
                    // The compressed image can't be transparent
                    drawColor(Color.WHITE)
                    decoders.zip(plan.places).forEach { (decoder, place) ->
                        val target = Rect(place.left, place.top, place.right, place.bottom)
                        val sampleSize = Integer.highestOneBit(max(1, decoder.width / max(1, target.width())))
                        val page = decoder.decode(sampleSize = sampleSize) ?: throw IOException("Can't read this image")
                        drawBitmap(page, null, target, paint)
                        page.recycle()
                    }
                }
                val image = Buffer()
                result.compress(Bitmap.CompressFormat.JPEG, QUALITY, image.outputStream())
                return Joined(image, plan)
            } finally {
                result.recycle()
            }
        } finally {
            decoders.forEach { it.recycle() }
        }
    }

    private const val BYTES_PER_PIXEL = 4
    private const val QUALITY = 95

    // JPEG can't be larger
    private const val MAX_SIDE = 65_500
}
