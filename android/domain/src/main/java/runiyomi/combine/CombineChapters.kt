package runiyomi.combine

import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.library.model.LibraryManga

/**
 * The chapters of several manga as one list.
 *
 * @param copies the same chapters from the other sources, by the id of the one that's shown.
 */
data class CombinedChapters(val chapters: List<Chapter>, val copies: Map<Long, List<Chapter>>) {

    /** Also the copies, for changes that would have no effect otherwise, as a chapter is read if any copy is. */
    fun withCopies(chapters: List<Chapter>): List<Chapter> = chapters.flatMap { listOf(it) + copies[it.id].orEmpty() }
}

/**
 * Makes one list of the chapters of each manga in [members], which are in the order in which they're preferred.
 *
 * Chapters with the same number are the same chapter, and only the preferred one is shown. A single source can have a number
 * more than once, such as from different groups, and all of those are shown as they would be on their own.
 *
 * @param eachOnce whether to leave out chapters another source already has.
 * @param keepId a chapter that has to be in the list, even if another source is preferred.
 */
fun combineChapters(members: List<List<Chapter>>, eachOnce: Boolean = true, keepId: Long? = null): CombinedChapters {
    val memberOf = HashMap<Double, Int>()
    if (keepId != null) {
        members.forEachIndexed { member, chapters ->
            val kept = chapters.find { it.id == keepId && it.isRecognizedNumber }
            if (kept != null) memberOf[kept.chapterNumber] = member
        }
    }
    members.forEachIndexed { member, chapters ->
        chapters.forEach { if (it.isRecognizedNumber) memberOf.getOrPut(it.chapterNumber) { member } }
    }

    val copies = HashMap<Double, MutableList<Chapter>>()
    val shown = ArrayList<PlacedChapter>()
    members.forEachIndexed { member, chapters ->
        var place = -1.0
        // From the first chapter on, so one without a number is placed after the chapter it follows
        chapters.sortedByDescending { it.sourceOrder }.forEach { chapter ->
            if (chapter.isRecognizedNumber) place = chapter.chapterNumber
            if (eachOnce && chapter.isRecognizedNumber && memberOf[chapter.chapterNumber] != member) {
                copies.getOrPut(chapter.chapterNumber) { mutableListOf() }.add(chapter)
            } else {
                shown.add(PlacedChapter(chapter, place, member))
            }
        }
    }

    // Sources list their newest chapter first
    val chapters = shown.sortedWith(newestFirst).mapIndexed { index, (chapter) ->
        val others = if (chapter.isRecognizedNumber) copies[chapter.chapterNumber].orEmpty() else emptyList()
        chapter.copy(
            sourceOrder = index.toLong(),
            read = chapter.read || others.any { it.read },
            bookmark = chapter.bookmark || others.any { it.bookmark },
        )
    }
    return CombinedChapters(
        chapters = chapters,
        copies = chapters.filter { it.isRecognizedNumber && it.chapterNumber in copies }
            .associate { it.id to copies.getValue(it.chapterNumber) },
    )
}

private data class PlacedChapter(val chapter: Chapter, val place: Double, val member: Int)

private val newestFirst = compareByDescending<PlacedChapter> { it.place }
    .thenBy { it.chapter.isRecognizedNumber }
    .thenBy { it.member }
    .thenBy { it.chapter.sourceOrder }

/** What the library shows for [members], of which [main] gives the title and cover. */
fun combineCounts(main: LibraryManga, members: List<LibraryManga>, chapters: List<Chapter>): LibraryManga {
    return main.copy(
        totalChapters = chapters.size.toLong(),
        readCount = chapters.count { it.read }.toLong(),
        bookmarkCount = chapters.count { it.bookmark }.toLong(),
        latestUpload = members.mapNotNull { it.latestUpload }.maxOrNull(),
        chapterFetchedAt = members.mapNotNull { it.chapterFetchedAt }.maxOrNull(),
        lastRead = members.mapNotNull { it.lastRead }.maxOrNull(),
    )
}
