package runiyomi.layout

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.ln
import kotlin.math.roundToInt

/** After this many spines comes a cover again. */
private const val SPINES = 6

/**
 * Which books of a shelf show their cover. The one that is being read does, and now and then another one, as covers are
 * easier to find than titles.
 *
 * @param reading null if nothing on this shelf is being read.
 */
internal fun facingFront(count: Int, reading: Int?): Set<Int> {
    if (count <= 0) return emptySet()
    val front = mutableSetOf(reading?.takeIf { it in 0 until count } ?: 0)
    val start = front.first()
    for (index in start + SPINES + 1 until count step SPINES + 1) front += index
    for (index in start - SPINES - 1 downTo 0 step SPINES + 1) front += index
    return front
}

/** The books that fit next to each other on each board. */
internal fun fillBoards(widths: List<Float>, room: Float): List<IntRange> = buildList {
    var start = 0
    var used = 0f
    widths.forEachIndexed { index, width ->
        if (index > start && used + width > room) {
            add(start until index)
            start = index
            used = 0f
        }
        used += width
    }
    if (widths.isNotEmpty()) add(start..widths.lastIndex)
}

/** In dp. A long series is a thick book. */
internal fun spineWidth(chapters: Long): Int =
    (34 + 4.5 * ln(1 + chapters.coerceAtLeast(0) / 4.0)).roundToInt().coerceIn(34, 62)

/** In dp, so books next to each other aren't all as high. Stays the same for each one. */
internal fun bookHeight(id: Long, highest: Int): Int = highest - listOf(8, 20, 4, 14, 26, 0, 17)[(id.mod(7L)).toInt()]

/** The colour of a cover, dark enough for white letters. Black and white ones get grey cloth. */
internal fun spineColor(tone: CoverTone?, id: Long): Color {
    var lightness = 0.34f + 0.03f * (id.mod(4L)).toInt()
    if (tone == null) return Color.hsl(260f, 0.06f, lightness - 0.12f)
    while (lightness > 0.1f) {
        val color = tone.color(maxSaturation = 0.62f, lightness)
        if (color.luminance() < DARK_ENOUGH) return color
        lightness -= 0.02f
    }
    return tone.color(0.62f, lightness)
}

/** White on it has a contrast of 4.5 to 1. */
private const val DARK_ENOUGH = 0.183f

/** How tiles are put together. @param ratio of the height to the width. */
internal enum class MosaicShape(val tiles: Int, val ratio: Float) {
    /** A big one with the new chapters and a small one next to it. */
    STAGE_WITH_NEWS(2, 0.82f),

    /** A big one with two small ones next to it. */
    STAGE(3, 0.82f),

    /** A big one with nothing but the new chapters next to it. */
    STAGE_ALONE(1, 0.82f),

    /** A wide one above two small ones, with a high one to their right. */
    LEFT(4, 0.68f),

    /** The same the other way around. */
    RIGHT(4, 0.68f),
    TRIO(3, 0.5f),
    PAIR(2, 0.66f),
    WIDE(1, 0.48f),
}

internal class MosaicBlock(val shape: MosaicShape, val start: Int)

/** @param hasStage begins with a big tile. */
internal fun mosaicBlocks(count: Int, hasStage: Boolean, hasNews: Boolean): List<MosaicBlock> = buildList {
    var start = 0
    fun put(shape: MosaicShape) {
        add(MosaicBlock(shape, start))
        start += shape.tiles
    }
    if (hasStage) {
        when {
            count == 0 -> return@buildList
            hasNews -> put(if (count == 1) MosaicShape.STAGE_ALONE else MosaicShape.STAGE_WITH_NEWS)
            count >= 3 -> put(MosaicShape.STAGE)
        }
    }
    val pattern = listOf(MosaicShape.LEFT, MosaicShape.WIDE, MosaicShape.RIGHT, MosaicShape.TRIO)
    var next = 0
    while (start < count) {
        val shape = pattern[next++ % pattern.size]
        put(
            when (val left = count - start) {
                in shape.tiles..Int.MAX_VALUE -> shape
                3 -> MosaicShape.TRIO
                2 -> MosaicShape.PAIR
                else -> MosaicShape.WIDE.also { check(left == 1) }
            },
        )
    }
}

internal fun twoDigits(number: Long) = number.toString().padStart(2, '0')

/** The places of [items], with the one that gets the most room first. */
internal fun <T> featuredFirst(items: List<T>, featured: Int?): List<Int> =
    if (featured == null) items.indices.toList() else listOf(featured) + (items.indices - featured)

/**
 * Where the manga of a category are if several of them share a row.
 *
 * @param rows the places in the category of those in each row.
 * @param hasFeatured whether the very first one is there out of order.
 */
internal class SectionRows(val rows: List<List<Int>>, hasFeatured: Boolean) {
    private val rowOf = rows.flatMapIndexed { row, places -> places.map { it to row } }.toMap()
    private val featured = if (hasFeatured) rows.firstOrNull()?.firstOrNull() else null

    val count get() = rows.size

    fun rowOf(place: Int) = rowOf[place] ?: 0

    /** The first manga of a row that is there by its title. */
    fun firstIn(row: Int): Int {
        if (row <= 0 || rows.isEmpty()) return 0
        return rows[row.coerceAtMost(rows.lastIndex)].firstOrNull { it != featured } ?: 0
    }
}
