package runiyomi.pages

import android.content.res.Configuration
import dev.icerock.moko.resources.StringResource
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import tachiyomi.i18n.MR

/** When to show two pages next to each other. */
enum class DoublePages(val label: StringResource) {
    OFF(MR.strings.double_pages_off),
    LANDSCAPE(MR.strings.double_pages_landscape),
    ALWAYS(MR.strings.double_pages_always),
    ;

    fun isActive(configuration: Configuration) = when (this) {
        OFF -> false
        LANDSCAPE -> configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        ALWAYS -> true
    }
}

/**
 * Two pages that are shown next to each other.
 *
 * The reader continues at the first one, so that none is skipped once they're apart again, e.g. after turning the
 * phone. At the end of a chapter it counts as the last page, as the chapter wouldn't be finished otherwise.
 */
class PagePair(val first: ReaderPage, val second: ReaderPage) :
    ReaderPage(if (second.index == second.chapter.pages?.lastIndex) second.index else first.index) {

    override var chapter = first.chapter

    val pages = listOf(first, second)

    val numbers get() = first.number..second.number
}

object PagePairs {

    /** Puts pages together by two, except those that have to be [isSingle]. */
    fun <T> group(pages: List<T>, isSingle: (T) -> Boolean): List<List<T>> = buildList {
        var index = 0
        while (index < pages.size) {
            val page = pages[index]
            val next = pages.getOrNull(index + 1)
            if (next == null || isSingle(page) || isSingle(next)) add(listOf(page)) else add(listOf(page, next))
            index += last().size
        }
    }

    /**
     * The page from which on the pairs move if it's shown by itself, seen from the page at [index]. Wide pages are by
     * themselves anyway, so it's the one after them.
     */
    fun <T> findStart(pages: List<T>, index: Int, isWide: (T) -> Boolean): Int {
        if (isWide(pages[index])) return minOf(index + 1, pages.lastIndex)
        var start = index
        while (start > 0 && !isWide(pages[start - 1])) start--
        return start
    }
}
