package runiyomi.reading

import tachiyomi.domain.chapter.model.Chapter

/**
 * Where someone goes on, in chapters that are in the order they are read.
 *
 * It's the chapter that was opened last, even if others were skipped before it, or the next one if that was finished. With nothing after
 * it, it stays there.
 *
 * @param lastOpened the id of the chapter that was opened last, if there is one.
 */
fun List<Chapter>.whereStopped(lastOpened: Long?): Chapter? {
    val at = indexOfFirst { it.id == lastOpened }
    if (at < 0) return firstOrNull { !it.read }
    return subList(at, size).firstOrNull { !it.read } ?: this[at]
}
