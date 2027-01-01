package runiyomi.account

import tachiyomi.domain.chapter.model.Chapter
import kotlin.math.roundToLong

/**
 * Chapters of one manga, in order and without doubles. Each is known by its number in thousandths, or by something below 0 if
 * it has no number of its own. Takes far less memory than a set of objects, as a large library has hundreds of thousands.
 */
class ChapterSet internal constructor(private val keys: LongArray) {

    val size get() = keys.size

    operator fun contains(key: Long) = keys.binarySearch(key) >= 0

    operator fun plus(other: ChapterSet) = if (other.size == 0) this else if (size == 0) other else chapterSet(*keys, *other.keys)

    operator fun minus(other: ChapterSet) = filter { it !in other }

    infix fun intersect(other: ChapterSet) = filter { it in other }

    fun isEmpty() = keys.isEmpty()

    fun toList() = keys.asList()

    private inline fun filter(keep: (Long) -> Boolean): ChapterSet {
        val kept = keys.filter(keep)
        return if (kept.size == size) this else ChapterSet(kept.toLongArray())
    }

    override fun equals(other: Any?) = other is ChapterSet && keys.contentEquals(other.keys)
    override fun hashCode() = keys.contentHashCode()
    override fun toString() = keys.joinToString(prefix = "[", postfix = "]")

    companion object {
        val EMPTY = ChapterSet(LongArray(0))
    }
}

fun chapterSet(vararg keys: Long): ChapterSet {
    if (keys.isEmpty()) return ChapterSet.EMPTY
    val sorted = keys.sortedArray()
    var size = 1
    for (at in 1..<sorted.size) if (sorted[at] != sorted[size - 1]) sorted[size++] = sorted[at]
    return ChapterSet(if (size == sorted.size) sorted else sorted.copyOf(size))
}

/**
 * How the [chapters] of a manga on this phone are known in an account.
 *
 * The number is enough for most, also when a source gives its chapters new addresses. Several groups can have translated
 * the same one, and then having read any copy is having read it. Where a number stands for different chapters, such as the
 * first of each season, or where there is none, the address is used.
 */
class ChapterKeys(private val chapters: List<Chapter>) {

    private val shared: Set<Long> = chapters.filter { it.isRecognizedNumber }
        .groupBy { it.number }
        .filterValues { same -> same.size > 1 && same.distinctBy { it.scanlator?.ifBlank { null } }.size < same.size }
        .keys

    private val Chapter.number get() = (chapterNumber * 1000).roundToLong()

    /** 32 bits are enough to tell the chapters of one manga apart. */
    private val Chapter.address get() = -1L - (url.hashCode().toLong() and 0xFFFFFFFFL)

    fun keyOf(chapter: Chapter): Long = if (chapter.isRecognizedNumber && chapter.number !in shared) chapter.number else chapter.address

    val read: ChapterSet by lazy { chapterSet(*chapters.filter { it.read }.map(::keyOf).toLongArray()) }

    /**
     * What is read here, under the names it's [known] by. Another phone that couldn't tell the number of a file knows it by its
     * address, and with only the number this phone would seem to have marked that one as unread.
     */
    fun read(known: SavedManga?): ChapterSet {
        if (known == null || known.read.isEmpty()) return read
        return chapterSet(
            *chapters.filter { it.read }.flatMap { chapter ->
                listOf(keyOf(chapter), chapter.address).filter { it in known.read }.ifEmpty { listOf(keyOf(chapter)) }
            }.toLongArray(),
        )
    }

    /** Where someone stopped, under the name it's [known] by if it's the same chapter. */
    fun keyOf(chapter: Chapter, known: SavedManga?): Long = chapter.address.takeIf { it == known?.last?.chapter } ?: keyOf(chapter)

    /** Those of the [known] chapters that are on this phone, read or not. */
    fun present(known: SavedManga?): ChapterSet {
        val wanted = known?.run { last?.let { read + chapterSet(it.chapter) } ?: read } ?: return ChapterSet.EMPTY
        return wanted intersect chapterSet(*chapters.flatMap { listOf(keyOf(it), it.address) }.toLongArray())
    }

    fun find(key: Long): Chapter? = chapters.find { keyOf(it) == key } ?: chapters.find { it.address == key }

    fun isRead(chapter: Chapter, read: ChapterSet) = keyOf(chapter) in read || chapter.address in read

    /** What to change for [read] to be what is read, by chapter id. */
    fun changes(read: ChapterSet): Map<Long, Boolean> = buildMap {
        chapters.groupBy(::keyOf).forEach { (_, copies) ->
            val wanted = copies.any { isRead(it, read) }
            if (wanted == copies.any { it.read }) return@forEach
            copies.forEach { if (it.read != wanted) put(it.id, wanted) }
        }
    }
}
