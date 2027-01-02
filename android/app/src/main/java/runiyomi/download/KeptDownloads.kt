package runiyomi.download

import tachiyomi.domain.chapter.model.Chapter

/*
 * Sources change the address of a chapter, or stop listing it. Its download then has to stay, and stay visible: only
 * the reader's own choice removes it.
 */

/**
 * Which of the [gone] chapters is listed again as one of the [new] ones, at another address. Only when there's no
 * doubt, as the wrong pages under a chapter are worse than an extra one in the list.
 */
internal fun listedAgain(gone: List<Chapter>, new: List<Chapter>): Map<Chapter, Chapter> {
    val found = mutableMapOf<Chapter, Chapter>()
    fun match(key: (Chapter) -> Any?) {
        val old = gone.filter { it !in found }.groupBy(key)
        val now = new.filter { it !in found.values }.groupBy(key)
        for ((what, olds) in old) {
            if (what == null) continue
            val one = olds.singleOrNull() ?: continue
            found[one] = now[what]?.singleOrNull() ?: continue
        }
    }
    val by = { it: Chapter -> it.scanlator?.trim().orEmpty() }
    match { it.name.trim().lowercase() to by(it) }
    match { if (it.isRecognizedNumber) it.chapterNumber to by(it) else null }
    return found
}

/**
 * The [listed] chapters with the [kept] ones between them, each next to what it stood next to [before], and numbered in
 * that order. [moved] has the new address of those that changed it.
 */
internal fun withKept(listed: List<Chapter>, kept: List<Chapter>, before: List<Chapter>, moved: Map<String, String>): List<Chapter> {
    if (kept.isEmpty()) return listed
    val all = listed.toMutableList()
    val old = before.sortedBy { it.sourceOrder }
    val staying = kept.toSet()
    fun placeOf(chapter: Chapter) = (moved[chapter.url] ?: chapter.url).let { url -> all.indexOfFirst { it.url == url } }.takeIf { it >= 0 }
    for ((at, chapter) in old.withIndex()) {
        if (chapter !in staying) continue
        // Looking below goes through everything when a source changed its whole list, so only when there is nothing above
        val place = (at - 1 downTo 0).firstNotNullOfOrNull { placeOf(old[it]) }?.plus(1)
            ?: (at + 1..old.lastIndex).firstNotNullOfOrNull { placeOf(old[it]) }
            ?: all.size
        all.add(place, chapter)
    }
    return all.mapIndexed { i, chapter -> chapter.copy(sourceOrder = i.toLong()) }
}

/**
 * Downloads that no chapter claims, but that one surely belongs to: the same name, with the mark of an address it no
 * longer has. [names] are those of the downloads, [valid] gives the ones a chapter may have and [plain] the one without a mark.
 */
internal fun lostDownloads(names: Set<String>, chapters: List<Chapter>, valid: (Chapter) -> List<String>, plain: (Chapter) -> String): Map<String, Chapter> {
    val marked = names.mapNotNull { name -> MARKED.matchEntire(name)?.let { it.groupValues[1] to name } }
    if (marked.isEmpty()) return emptyMap()
    val (here, missing) = chapters.partition { chapter -> valid(chapter).any { it in names } }
    val claimed = here.flatMapTo(mutableSetOf(), valid)
    val lost = marked.filter { it.second !in claimed }.groupBy({ it.first }, { it.second })
    if (lost.isEmpty()) return emptyMap()
    // Also among those that have their download, as two seasons can each have a first chapter
    val named = chapters.groupBy(plain)
    return missing.mapNotNull { chapter ->
        val name = plain(chapter)
        val download = lost[name]?.singleOrNull() ?: return@mapNotNull null
        if (named.getValue(name).size == 1) download to chapter else null
    }.toMap()
}

private val MARKED = Regex("(.+)_[0-9a-f]{6}(?:\\.cbz)?")
