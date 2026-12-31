package runiyomi.combine

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import tachiyomi.domain.category.repository.CategoryRepository
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.domain.track.repository.TrackRepository
import kotlin.time.Clock

/**
 * A manga with its chapters, or several that are shown as one.
 *
 * @param members in the order in which their chapters are preferred. Only the manga itself if it isn't combined.
 */
data class MangaEntry(val main: Manga, val members: List<Manga>, private val combined: CombinedChapters) {

    val isCombined get() = members.size > 1
    val chapters get() = combined.chapters

    private val membersById = members.associateBy { it.id }

    /** The manga the chapter belongs to, which has its source, downloads and files. */
    fun ownerOf(chapter: Chapter): Manga = membersById[chapter.mangaId] ?: main

    fun byOwner(chapters: List<Chapter>): Map<Manga, List<Chapter>> = chapters.groupBy(::ownerOf)

    fun withCopies(chapters: List<Chapter>): List<Chapter> = combined.withCopies(chapters)
}

/** @param members all manga behind what the library shows, in the order in which their chapters are preferred. */
data class LibraryEntry(val manga: LibraryManga, val members: List<LibraryManga>)

/**
 * What the user chose for a combined manga.
 *
 * @param members in the order in which their chapters are preferred. With only one there is nothing left to combine.
 * @param separated those that are shown on their own again.
 */
data class CombineChoice(val members: List<Manga>, val main: Manga, val separated: List<Manga> = emptyList())

/** Puts together what the user combined, see [CombinedManga]. Works the same for manga that aren't combined. */
@Inject
class CombinedEntries(
    private val combinedManga: CombinedManga,
    private val mangaRepository: MangaRepository,
    private val chapterRepository: ChapterRepository,
    private val categoryRepository: CategoryRepository,
    private val trackRepository: TrackRepository,
    private val libraryPreferences: LibraryPreferences,
) {

    /**
     * The manga that [mangaId] is shown with, itself included.
     *
     * Those that are no longer in the library are left out, but not forgotten, as they come back from the trash.
     */
    private suspend fun getMembers(manga: Manga): Members {
        val group = combinedManga.find(manga.key) ?: return Members(manga)
        val members = group.members.mapNotNull {
            if (it == manga.key) manga else mangaRepository.getMangaByUrlAndSourceId(it.url, it.source)
        }
        return Members.of(manga, group, members)
    }

    suspend fun getMembers(mangaId: Long): List<Manga> = getMembers(mangaRepository.getMangaById(mangaId)).all

    suspend fun getMain(mangaId: Long): Manga = getMembers(mangaRepository.getMangaById(mangaId)).main

    /** @param keepChapterId a chapter that has to be in the list, even if another source is preferred. */
    suspend fun await(mangaId: Long, applyScanlatorFilter: Boolean = false, keepChapterId: Long? = null): MangaEntry {
        val members = getMembers(mangaRepository.getMangaById(mangaId))
        val chapters = members.all.map { chapterRepository.getChapterByMangaId(it.id, applyScanlatorFilter) }
        return members.toEntry(chapters, libraryPreferences.combinedChaptersOnce.get(), keepChapterId)
    }

    /** The id of the manga to show instead of [mangaId], which is usually itself. */
    fun getMainIdAsFlow(mangaId: Long): Flow<Long> {
        return combinedManga.groups
            .map { groups -> if (groups.isEmpty()) mangaId else getMain(mangaId).id }
            .distinctUntilChanged()
    }

    /** @param alone whether to leave out the manga it's combined with. */
    suspend fun subscribe(mangaId: Long, applyScanlatorFilter: Boolean, alone: Boolean = false): Flow<MangaEntry> {
        val manga = mangaRepository.getMangaByIdAsFlow(mangaId)
        val single = combine(
            manga,
            chapterRepository.getChapterByMangaIdAsFlow(mangaId, applyScanlatorFilter),
        ) { manga, chapters -> Members(manga).toEntry(listOf(chapters), eachOnce = true) }
        if (alone) return single

        return combine(manga.map { it.key }.distinctUntilChanged(), combinedManga.groups) { key, groups ->
            groups.find { key in it.members }
        }
            .distinctUntilChanged()
            .flatMapLatest { group ->
                if (group == null) return@flatMapLatest single
                val others = group.members.map { mangaRepository.getMangaByUrlAndSourceIdAsFlow(it.url, it.source) }
                combine(manga, combine(others) { it.filterNotNull() }) { manga, members ->
                    Members.of(manga, group, members)
                }
                    .distinctUntilChanged()
                    .flatMapLatest { members ->
                        val chapters = members.all.map {
                            chapterRepository.getChapterByMangaIdAsFlow(it.id, applyScanlatorFilter)
                        }
                        combine(combine(chapters) { it.toList() }, libraryPreferences.combinedChaptersOnce.changes()) {
                                chapters,
                                once,
                            ->
                            members.toEntry(chapters, once)
                        }
                    }
            }
    }

    /** The library with combined manga as one. */
    fun subscribeLibrary(library: Flow<List<LibraryManga>>): Flow<List<LibraryEntry>> {
        // Reading all chapters takes a moment, so only when something about these manga changed
        var known = emptyMap<Triple<CombinedGroup, List<LibraryManga>, Boolean>, LibraryManga>()
        return combinedManga.groups.flatMapLatest { groups ->
            if (groups.isEmpty()) return@flatMapLatest library.map { all -> all.map { LibraryEntry(it, listOf(it)) } }

            val groupOf = groups.flatMap { group -> group.members.map { it to group } }.toMap()
            combine(library, libraryPreferences.combinedChaptersOnce.changes()) { all, once ->
                val members = all.filter { it.manga.key in groupOf }.groupBy { groupOf.getValue(it.manga.key) }
                    .filterValues { it.size > 1 }
                    .mapValues { (group, manga) -> manga.sortedBy { group.members.indexOf(it.manga.key) } }
                val counts = members.entries.associate { (group, manga) ->
                    val main = manga.find { it.manga.key == group.main } ?: manga.first()
                    val key = Triple(group, manga, once)
                    key to (known[key] ?: countChapters(main, manga, once))
                }
                known = counts

                all.mapNotNull { manga ->
                    val group = groupOf[manga.manga.key]
                    val together = members[group] ?: return@mapNotNull LibraryEntry(manga, listOf(manga))
                    val shown = counts.getValue(Triple(group!!, together, once))
                    // In the place of the main one
                    if (shown.id == manga.id) LibraryEntry(shown, together) else null
                }
            }
        }
    }

    private suspend fun countChapters(main: LibraryManga, members: List<LibraryManga>, once: Boolean): LibraryManga {
        val chapters = members.map { chapterRepository.getChapterByMangaId(it.id, applyScanlatorFilter = true) }
        return combineCounts(main, members, combineChapters(chapters, once).chapters)
    }

    suspend fun save(choice: CombineChoice) {
        val isCombined = choice.members.size > 1
        val separated = if (isCombined) choice.separated else choice.separated + choice.members
        separate(separated)
        if (isCombined) combine(choice.members, choice.main)
    }

    /**
     * Shows [members] as one from now on. Those that weren't in the library are added to it.
     *
     * They get the same categories, and [main] gets the trackers it doesn't have yet.
     *
     * @param members in the order in which their chapters are preferred.
     */
    private suspend fun combine(members: List<Manga>, main: Manga) {
        val previous = combinedManga.find(main.key)?.takeIf { it.main != main.key }?.main
            ?.let { mangaRepository.getMangaByUrlAndSourceId(it.url, it.source) }
        val now = Clock.System.now()
        mangaRepository.updateAll(
            members.filter { !it.favorite || (it.id == main.id && previous != null) }.map { manga ->
                MangaUpdate(manga.id) {
                    if (!manga.favorite) favoriteAt = now
                    if (manga.id == main.id && previous != null) {
                        // What the user set for the entry stays when another manga gives the title
                        viewerFlags = previous.viewerFlags
                        chapterFlags = previous.chapterFlags
                        if (manga.notes.isBlank()) notes = previous.notes
                    }
                }
            },
        )

        val categories = members.flatMap { categoryRepository.getCategoriesByMangaId(it.id) }.map { it.id }.distinct()
        members.forEach { mangaRepository.setMangaCategories(it.id, categories.filter { id -> id > 0 }) }

        val tracked = trackRepository.getTracksByMangaId(main.id).map { it.trackerId }
        val tracks = members.filter { it.id != main.id }.flatMap { trackRepository.getTracksByMangaId(it.id) }
            .filter { it.trackerId !in tracked }
            .distinctBy { it.trackerId }
        if (tracks.isNotEmpty()) trackRepository.upsertAll(tracks.map { it.copy(mangaId = main.id) })

        combinedManga.add(CombinedGroup(members.map { it.key }, main.key))
    }

    /** Shows [manga] on their own again. What was read in one source is marked in the others first. */
    private suspend fun separate(manga: List<Manga>) {
        manga.mapNotNull { combinedManga.find(it.key) }.distinct().forEach { group ->
            val member = manga.first { it.key in group.members }
            chapterRepository.updateAll(getMissingProgress(await(member.id)))
        }
        combinedManga.remove(manga.map { it.key })
    }

    /** For manga that leave the library. */
    fun forget(manga: List<Manga>) = combinedManga.remove(manga.map { it.key })

    /** The part of [new] that isn't there from another source, so nothing is downloaded twice. */
    suspend fun withoutCopies(manga: Manga, new: List<Chapter>): List<Chapter> {
        if (!libraryPreferences.combinedChaptersOnce.get()) return new
        val members = getMembers(manga).all
        if (members.size < 2) return new
        val place = members.indexOfFirst { it.id == manga.id }
        val others = members.withIndex().filter { it.value.id != manga.id }.flatMap { (index, member) ->
            chapterRepository.getChapterByMangaId(member.id).filter { it.isRecognizedNumber }.map { index to it }
        }.groupBy({ it.second.chapterNumber }, { it })
        return new.filter { chapter ->
            // The preferred source has it, or another one had it earlier
            !chapter.isRecognizedNumber || others[chapter.chapterNumber].orEmpty()
                .none { (index, other) -> index < place || other.dateFetch < chapter.dateFetch }
        }
    }

    private data class Members(val main: Manga, val all: List<Manga> = listOf(main)) {

        fun toEntry(chapters: List<List<Chapter>>, eachOnce: Boolean, keepId: Long? = null): MangaEntry {
            val combined = if (all.size == 1) {
                CombinedChapters(chapters.single(), emptyMap())
            } else {
                combineChapters(chapters, eachOnce, keepId)
            }
            return MangaEntry(main, all, combined)
        }

        companion object {
            fun of(manga: Manga, group: CombinedGroup, members: List<Manga>): Members {
                val inLibrary = members.filter { it.favorite }
                if (inLibrary.size < 2 || inLibrary.none { it.id == manga.id }) return Members(manga)
                return Members(inLibrary.find { it.key == group.main } ?: inLibrary.first(), inLibrary)
            }
        }
    }
}

/** What has to change so every copy of a chapter has what the user sees for it. */
internal fun getMissingProgress(entry: MangaEntry): List<ChapterUpdate> {
    // The shown chapter already has the progress of its copies, so it can't tell whether it needs an update
    return entry.chapters.flatMap { shown ->
        entry.withCopies(listOf(shown)).takeIf { it.size > 1 && (shown.read || shown.bookmark) }.orEmpty()
            .map { copy ->
                ChapterUpdate(copy.id) {
                    if (shown.read) read = true
                    if (shown.bookmark) bookmark = true
                }
            }
    }
}
