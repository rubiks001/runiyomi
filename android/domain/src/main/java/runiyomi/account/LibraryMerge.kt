package runiyomi.account

import runiyomi.combine.CombinedGroup
import runiyomi.combine.MangaKey

/** What to do when a phone and the account both have a library and never met before. */
enum class FirstSync { TOGETHER, PHONE, SAVED }

/** A phone's library, and for each manga the known chapters that are on it, read or not. */
class PhoneLibrary(val library: Library, val present: Map<MangaKey, ChapterSet>)

/**
 * What the phone knows of the account since the last sync. What differs from it on one side was changed there, which is how a
 * removed manga can be told from one that the other side hasn't got yet.
 *
 * @param library what the account has.
 * @param waiting manga that this phone couldn't show, such as those whose files aren't on it.
 * @param missing read chapters that this phone doesn't know yet.
 */
class Synced(val library: Library, val waiting: Set<MangaKey>, val missing: Map<MangaKey, ChapterSet>) {
    companion object {
        /**
         * @param saved what the account has now.
         * @param wanted what the phone was told to have.
         * @param phone what it has now.
         */
        fun after(saved: Library, wanted: Library, phone: PhoneLibrary) = Synced(
            library = saved,
            waiting = wanted.manga.keys - phone.library.manga.keys,
            missing = wanted.manga.mapValues { (key, saved) -> known(saved) - (phone.present[key] ?: ChapterSet.EMPTY) }.filterValues { !it.isEmpty() },
        )

        private fun known(saved: SavedManga) = saved.last?.let { saved.read + chapterSet(it.chapter) } ?: saved.read
    }
}

/** Both the phone and the account have this afterwards. */
fun mergeLibraries(synced: Synced?, phone: PhoneLibrary, saved: Library, first: FirstSync): Library {
    if (synced == null && first == FirstSync.PHONE) return phone.library.tidy()
    if (synced == null && first == FirstSync.SAVED) return saved.tidy()
    val base = synced?.library ?: Library()
    val here = phone.library

    val categories = mergeCategories(base.categories, here.categories, saved.categories)
    val manga = LinkedHashMap<MangaKey, SavedManga>()
    for (key in saved.manga.keys + here.manga.keys) {
        val waited = synced != null && key in synced.waiting
        // What this phone couldn't show can't have been changed on it either
        val before = base.manga[key].takeUnless { waited && key in here.manga }
        val mine = here.manga[key]
        val theirs = saved.manga[key]
        val merged = when {
            mine != null && theirs != null ->
                merge(before, mine, theirs, phone.present[key] ?: ChapterSet.EMPTY, synced?.missing?.get(key) ?: ChapterSet.EMPTY)
            mine != null -> mine.takeIf { before == null || it.goesOnFrom(before) }
                ?.let { if (before == null) it else it.copy(read = it.read + (synced?.missing?.get(key)?.intersect(before.read) ?: ChapterSet.EMPTY)) }
            theirs != null -> theirs.takeIf { before == null || waited || it.goesOnFrom(before) }
            else -> null
        }
        if (merged != null) manga[key] = merged
    }

    return Library(
        categories = categories,
        manga = manga,
        groups = mergeGroups(base.groups, here.groups, saved.groups, synced?.waiting.orEmpty()),
        stores = merge(base.stores.associateBy { it.indexUrl }, here.stores.associateBy { it.indexUrl }, saved.stores.associateBy { it.indexUrl }).values.toList(),
        sources = here.sources + saved.sources,
    ).tidy()
}

/** Whether so much is gone that it may be a mistake, such as an app whose data was lost. */
fun losesMuch(before: Library, after: Library): Boolean {
    val gone = before.manga.keys.count { it !in after.manga }
    return before.manga.size >= 20 && gone * 2 > before.manga.size
}

private fun merge(before: SavedManga?, mine: SavedManga, theirs: SavedManga, present: ChapterSet, missing: ChapterSet): SavedManga {
    val known = before ?: SavedManga("")
    // Read at the last sync, on this phone then as well, and not read anymore: someone marked it as unread
    val unread = ((known.read - mine.read) intersect present) - missing
    val read = (theirs.read + (mine.read - known.read)) - unread
    return SavedManga(
        // The phone's own name isn't changed by this, so the two would otherwise take turns
        title = theirs.title,
        categories = (theirs.categories + (mine.categories - known.categories)) - (known.categories - mine.categories),
        read = read,
        last = mergeLast(known.last, mine.last, theirs.last, present, missing),
        added = listOf(mine.added, theirs.added).filter { it > 0 }.minOrNull() ?: 0,
    )
}

private fun mergeLast(before: LastRead?, mine: LastRead?, theirs: LastRead?, present: ChapterSet, missing: ChapterSet): LastRead? {
    // A chapter this phone hasn't got yet can't be the one it went on from
    val wasHere = before == null || (before.chapter in present && before.chapter !in missing)
    return when {
        mine == before -> theirs
        // Also if it's gone or an older one, as the history can be cleared
        theirs == before && wasHere -> mine
        mine == null || (theirs != null && theirs.at >= mine.at) -> theirs
        else -> mine
    }
}

/** Whether someone did something with it, so that it's kept although it was removed on the other side. */
private fun SavedManga.goesOnFrom(before: SavedManga) =
    !(read - before.read).isEmpty() || (last?.at ?: 0) > (before.last?.at ?: 0) || categories != before.categories

/** All that is on both sides or was added on one of them. */
private fun <K, V> merge(before: Map<K, V>, mine: Map<K, V>, theirs: Map<K, V>): Map<K, V> =
    (mine.filterKeys { it !in before } + theirs) - (before.keys - mine.keys)

private fun mergeCategories(before: List<String>, mine: List<String>, theirs: List<String>): List<String> {
    val kept = (theirs + (mine - before.toSet())).toSet() - (before - mine.toSet()).toSet()
    val common = kept.filter { it in before && it in mine }.toSet()
    val moved = mine.filter { it in common } != before.filter { it in common }
    val (order, rest) = if (moved) mine to theirs else theirs to mine
    val sorted = order.filterTo(ArrayList()) { it in kept }
    rest.forEachIndexed { at, name ->
        if (name !in kept || name in sorted) return@forEachIndexed
        // Next to the ones it is next to on its own side
        val previous = rest.subList(0, at).lastOrNull { it in sorted }
        val next = rest.subList(at, rest.size).find { it in sorted }
        sorted.add(if (previous != null) sorted.indexOf(previous) + 1 else if (next != null) sorted.indexOf(next) else sorted.size, name)
    }
    return sorted
}

/** @param waiting those this phone can't show, so a group with them looks smaller here or isn't there at all. */
private fun mergeGroups(
    before: List<CombinedGroup>,
    mine: List<CombinedGroup>,
    theirs: List<CombinedGroup>,
    waiting: Set<MangaKey>,
): List<CombinedGroup> {
    val shown = before.associateWith { group -> group.within { it !in waiting } }
    val added = mine - before.toSet() - shown.values.filterNotNull().toSet()
    val removed = shown.filter { (group, smaller) -> smaller != null && smaller !in mine && group !in mine }.keys
    // A manga is only in one of them, and the newest wish for it is the phone's
    return (theirs - removed).filter { group -> added.none { new -> new.members.any { it in group.members } } } + added
}

/** Without anything that points to what isn't there, and always in the same order. */
fun Library.tidy(): Library {
    val names = categories.toSet()
    val used = manga.keys.mapTo(HashSet()) { it.source }
    return copy(
        categories = categories.distinct(),
        manga = manga.mapValues { (_, saved) ->
            val last = saved.last?.clean(saved.read)
            val inside = saved.categories.filterTo(LinkedHashSet()) { it in names }
            if (last == saved.last && inside == saved.categories) saved else saved.copy(categories = inside, last = last)
        },
        groups = groups.mapNotNull { group -> group.within { it in manga } }.sortedBy { group -> group.members.minOf { "${it.source} ${it.url}" } },
        stores = stores.distinctBy { it.indexUrl }.sortedBy { it.indexUrl },
        sources = sources.filterKeys { it in used }.toSortedMap(),
    )
}

/** What is left of it with only some of its manga, or null if that's nothing to combine. */
private fun CombinedGroup.within(isThere: (MangaKey) -> Boolean): CombinedGroup? {
    val left = members.filter(isThere).distinct()
    return if (left.size < 2) null else CombinedGroup(left, main.takeIf { it in left } ?: left.first())
}
