package runiyomi.pages

import dev.icerock.moko.resources.StringResource
import eu.kanade.tachiyomi.util.lang.compareToCaseInsensitiveNaturalOrder
import tachiyomi.i18n.MR

enum class PageOrder(val label: StringResource) {
    NAME(MR.strings.page_order_name),
    DATE(MR.strings.page_order_date),
    SIZE(MR.strings.page_order_size),
}

/**
 * Puts the pages of a local chapter in order.
 *
 * @param ownOrder the names of the pages as the user rearranged them, which wins over the other settings.
 */
class PageArranger(
    private val order: PageOrder = PageOrder.NAME,
    private val isReversed: Boolean = false,
    private val ownOrder: List<String>? = null,
) {

    /** Archives only tell the names, so their pages stay in the order of those. */
    data class Info(val name: String, val lastModified: Long = 0, val size: Long = 0)

    fun <T> arrange(pages: List<T>, info: (T) -> Info): List<T> {
        val byName = Comparator<Pair<T, Info>> { a, b ->
            a.second.name.compareToCaseInsensitiveNaturalOrder(b.second.name)
        }
        val comparator = when (order) {
            PageOrder.NAME -> byName
            PageOrder.DATE -> compareBy<Pair<T, Info>> { it.second.lastModified }.then(byName)
            PageOrder.SIZE -> compareBy<Pair<T, Info>> { it.second.size }.then(byName)
        }
        val known = pages.map { it to info(it) }
        if (ownOrder == null) {
            return known.sortedWith(if (isReversed) comparator.reversed() else comparator).map { it.first }
        }

        val positions = ownOrder.withIndex().associate { (index, name) -> name to index }
        val sorted = known.sortedWith(byName)
        val arranged = sorted.filter { it.second.name in positions }
            .sortedBy { positions.getValue(it.second.name) }
            .toMutableList()
        // Pages added since then go after the one they would normally follow
        sorted.forEachIndexed { index, page ->
            if (page.second.name in positions) return@forEachIndexed
            val previous = sorted.getOrNull(index - 1)
            arranged.add(if (previous == null) 0 else arranged.indexOf(previous) + 1, page)
        }
        return arranged.map { it.first }
    }
}
