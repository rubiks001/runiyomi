package tachiyomi.source.local.io

/**
 * Puts things in the order the user gave them.
 *
 * @param sorted all of them in their usual order.
 * @param names the user's order. What isn't in it was added later and goes after the one it would normally follow.
 */
fun <T> arrangeBy(names: List<String>, sorted: List<T>, name: (T) -> String): List<T> {
    val positions = names.withIndex().associate { (index, name) -> name to index }
    val arranged = sorted.filter { name(it) in positions }
        .sortedBy { positions.getValue(name(it)) }
        .toMutableList()
    sorted.forEachIndexed { index, item ->
        if (name(item) in positions) return@forEachIndexed
        val previous = sorted.getOrNull(index - 1)
        arranged.add(if (previous == null) 0 else arranged.indexOf(previous) + 1, item)
    }
    return arranged
}
