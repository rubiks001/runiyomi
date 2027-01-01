package runiyomi.local

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import eu.kanade.tachiyomi.util.lang.compareToCaseInsensitiveNaturalOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import tachiyomi.core.common.util.system.VideoUtil
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.storage.service.FolderShelfSort
import tachiyomi.domain.storage.service.StoragePreferences
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.io.LocalMangaFolder
import tachiyomi.source.local.io.LocalMangaUrl
import tachiyomi.source.local.io.LocalSourceFileSystem

/** @param videos how many of the [total] files and folders in it are videos. */
@Immutable
data class ShelfFolder(
    val url: String,
    val title: String,
    val manga: Manga,
    val total: Int,
    val videos: Int,
    val seen: Int,
    val changed: Long,
    /** In bytes, and only known while the folders are sorted by it. */
    val size: Long?,
) {
    val isVideos: Boolean get() = videos > 0 && videos * 2 >= total
}

/**
 * One of the places that are read, with the folders in it.
 *
 * @param isPhone for all the folders that were found on the phone together.
 */
@Immutable
data class Shelf(val id: String, val name: String?, val folders: List<ShelfFolder>, val isPhone: Boolean = false)

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class FolderShelfViewModel(
    private val fileSystem: LocalSourceFileSystem,
    private val getChapters: GetChaptersByMangaId,
    private val preferences: StoragePreferences,
    private val actions: LocalFolderActions,
    private val localSource: LocalSource,
    reader: LocalReader,
) : ViewModel() {

    data class State(val shelves: List<Shelf>, val hidden: List<Pair<String, String>>)

    /** Backwards is from Z to A, or with the oldest or the smallest first. */
    data class Order(val by: FolderShelfSort, val isReversed: Boolean)

    val progress = reader.progress
    private val refreshes = MutableStateFlow(0)

    val order: StateFlow<Order> = combine(
        preferences.folderShelfSort.changes(),
        preferences.folderShelfReversed.changes(),
        ::Order,
    ).stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        Order(preferences.folderShelfSort.get(), preferences.folderShelfReversed.get()),
    )

    /** Null until the folders are read the first time. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<State?> = combine(
        refreshes,
        preferences.localFolders.changes(),
        preferences.showPhoneVideos.changes(),
        preferences.hiddenLocalManga.changes(),
        // Reading them can bring new covers and chapters, and deleting one or undoing that takes a moment
        merge(
            reader.progress.map { it == null }.distinctUntilChanged(),
            localSource.deletedManga,
            order,
        ),
    ) { _, _, _, hidden, _ -> hidden }
        .mapLatest { load(it, order.value) }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The same one again turns it around. */
    fun sortBy(sort: FolderShelfSort) {
        val (by, isReversed) = order.value
        preferences.folderShelfReversed.set(by == sort && !isReversed)
        preferences.folderShelfSort.set(sort)
    }

    fun refresh() = refreshes.update { it + 1 }

    fun hide(url: String) = preferences.hiddenLocalManga.set(preferences.hiddenLocalManga.get() + url)

    /** Deletes the real folder. Only call this once the user has confirmed it. */
    fun delete(folder: ShelfFolder) = actions.delete { listOf(folder.manga) }

    fun show(url: String) = preferences.hiddenLocalManga.set(preferences.hiddenLocalManga.get() - url)

    private suspend fun load(hidden: Set<String>, order: Order): State = coroutineScope {
        val names = fileSystem.getFolderNames(mainName = "").toMap()
        val (gone, here) = fileSystem.getMangaFolders(withHidden = true).partition { it.url in hidden }
        val readers = Dispatchers.IO.limitedParallelism(6)
        val shelves = here
            .groupBy { folder ->
                LocalMangaUrl.parse(folder.url)?.first.let { if (fileSystem.isPhoneFolder(it)) PHONE else it }
            }
            .map { (id, folders) ->
                val cards = folders.map { async(readers) { read(it, withSize = order.by == FolderShelfSort.SIZE) } }.awaitAll()
                Shelf(
                    id = id.orEmpty(),
                    name = names[id]?.ifEmpty { null },
                    isPhone = id == PHONE,
                    // What lies in the folder itself comes first
                    folders = cards.sortedWith(
                        compareBy<ShelfFolder> { !LocalMangaUrl.isLooseFiles(it.url) }.then(order.comparator()),
                    ),
                )
            }
        State(
            shelves = shelves.sortedWith(compareBy({ it.id.isNotEmpty() }, { it.isPhone }, { it.name.orEmpty().lowercase() })),
            // Also those that can't be reached now, so they can still be brought back
            hidden = (gone.map { it.url to it.title } + (hidden - gone.map { it.url }.toSet()).map { it to nameOf(it, names) })
                .sortedBy { it.second.lowercase() },
        )
    }

    private fun nameOf(url: String, names: Map<String?, String>): String {
        val (folder, name) = LocalMangaUrl.parse(url) ?: return url
        return if (name == LocalMangaUrl.LOOSE_FILES) names[folder] ?: name else name
    }

    private suspend fun read(folder: LocalMangaFolder, withSize: Boolean): ShelfFolder {
        val files = folder.directory.file?.let { fileSystem.listManga(folder.url, it) }.orEmpty()
            .filter { !it.isHidden && (it.isDirectory || LocalSourceFileSystem.isLooseFile(it) || it.extension.lowercase() in archives) }
        val manga = actions.mangaOf(folder)
        val chapters = getChapters.await(manga.id)
        return ShelfFolder(
            url = folder.url,
            title = manga.title,
            manga = manga,
            total = when {
                chapters.isNotEmpty() -> chapters.size
                files.isNotEmpty() -> files.size
                // Images on their own are read as one chapter
                folder.directory.file?.let(fileSystem::list).orEmpty().any { !it.isDirectory && !it.isHidden } -> 1
                else -> 0
            },
            videos = files.count { VideoUtil.isVideo(it.name) },
            seen = chapters.count { it.read },
            changed = folder.directory.lastModified,
            size = if (withSize) localSource.sizeOf(folder) else null,
        )
    }

    private companion object {
        const val PHONE = "phone"
        val archives = setOf("zip", "rar", "7z", "tar")
    }
}

internal fun FolderShelfViewModel.Order.comparator(): Comparator<ShelfFolder> {
    val byName = Comparator<ShelfFolder> { a, b -> a.title.compareToCaseInsensitiveNaturalOrder(b.title) }
    val comparator: Comparator<ShelfFolder> = when (by) {
        FolderShelfSort.NAME -> byName
        FolderShelfSort.CHANGED -> compareByDescending { it.changed }
        FolderShelfSort.SIZE -> compareByDescending { it.size ?: 0 }
    }
    return (if (isReversed) comparator.reversed() else comparator).then(byName)
}
