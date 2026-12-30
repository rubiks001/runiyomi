package runiyomi.saved

import eu.kanade.tachiyomi.util.lang.compareToCaseInsensitiveNaturalOrder

/**
 * An image saved from the reader or from a manga's cover.
 *
 * @param uri identifies the image. A media uri from Android 10, a file uri before that.
 * @param name the file name, with its extension.
 * @param folder the folder inside the app's picture folder, which is the manga's title. Empty if it's in none.
 */
data class SavedPage(
    val uri: String,
    val name: String,
    val folder: String,
    val size: Long,
    val modifiedAt: Long,
) {
    /** Changes with the image's content, so an edited image isn't shown from an old cache. */
    val version: String get() = "$uri#$modifiedAt#$size"

    val title: String get() = name.substringBeforeLast('.', missingDelimiterValue = name)

    val extension: String get() = name.substringAfterLast('.', missingDelimiterValue = "")
}

/** @param title the manga's title, or null for the images that are in no folder. */
data class SavedPageGroup(val title: String?, val pages: List<SavedPage>)

enum class SavedPagesSort { NEWEST, OLDEST, NAME }

private val byName = Comparator<SavedPage> { a, b -> a.name.compareToCaseInsensitiveNaturalOrder(b.name) }

/** Sorts the images that match [query] and puts them in one group per manga, or in a single one. */
fun List<SavedPage>.toGroups(
    sort: SavedPagesSort,
    byManga: Boolean,
    query: String? = null,
): List<SavedPageGroup> {
    val words = query.orEmpty().split(' ').filter { it.isNotBlank() }
    val sorted = this
        .filter { page -> words.all { page.name.contains(it, true) || page.folder.contains(it, true) } }
        .sortedWith(
            when (sort) {
                SavedPagesSort.NEWEST -> compareByDescending<SavedPage> { it.modifiedAt }.then(byName)
                SavedPagesSort.OLDEST -> compareBy<SavedPage> { it.modifiedAt }.then(byName)
                SavedPagesSort.NAME -> byName
            },
        )
    if (sorted.isEmpty()) return emptyList()
    if (!byManga) return listOf(SavedPageGroup(title = null, pages = sorted))

    // By date, the groups already come in the order of their first image
    val groups = sorted.groupBy { it.folder }.map { (folder, pages) ->
        SavedPageGroup(title = folder.ifEmpty { null }, pages = pages)
    }
    return if (sort == SavedPagesSort.NAME) {
        groups.sortedWith { a, b ->
            when {
                a.title == null -> 1
                b.title == null -> -1
                else -> a.title.compareToCaseInsensitiveNaturalOrder(b.title)
            }
        }
    } else {
        groups
    }
}

/** Returns "[title]", or "[title] (2)" and so on if [taken] has it already. Neither includes an extension. */
fun freeTitle(title: String, taken: Collection<String>): String {
    val names = taken.mapTo(mutableSetOf()) { it.lowercase() }
    return sequenceOf(title)
        .plus(generateSequence(2) { it + 1 }.map { "$title ($it)" })
        .first { it.lowercase() !in names }
}
