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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import tachiyomi.core.common.util.system.VideoUtil
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.manga.interactor.GetMangaByUrlAndSourceId
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.storage.service.StoragePreferences
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.image.LocalCoverManager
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
    private val coverManager: LocalCoverManager,
    private val getManga: GetMangaByUrlAndSourceId,
    private val getChapters: GetChaptersByMangaId,
    private val networkToLocalManga: NetworkToLocalManga,
    private val preferences: StoragePreferences,
    reader: LocalReader,
) : ViewModel() {

    data class State(val shelves: List<Shelf>, val hidden: List<Pair<String, String>>)

    val progress = reader.progress
    private val refreshes = MutableStateFlow(0)

    /** Null until the folders are read the first time. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<State?> = combine(
        refreshes,
        preferences.localFolders.changes(),
        preferences.showPhoneVideos.changes(),
        preferences.hiddenLocalManga.changes(),
        // Reading them can bring new covers and chapters
        reader.progress.map { it == null }.distinctUntilChanged(),
    ) { _, _, _, hidden, _ -> hidden }
        .mapLatest(::load)
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun refresh() = refreshes.update { it + 1 }

    fun hide(url: String) = preferences.hiddenLocalManga.set(preferences.hiddenLocalManga.get() + url)

    fun show(url: String) = preferences.hiddenLocalManga.set(preferences.hiddenLocalManga.get() - url)

    private suspend fun load(hidden: Set<String>): State = coroutineScope {
        val names = fileSystem.getFolderNames(mainName = "").toMap()
        val (gone, here) = fileSystem.getMangaFolders(withHidden = true).partition { it.url in hidden }
        val readers = Dispatchers.IO.limitedParallelism(6)
        val shelves = here
            .groupBy { folder ->
                LocalMangaUrl.parse(folder.url)?.first.let { if (fileSystem.isPhoneFolder(it)) PHONE else it }
            }
            .map { (id, folders) ->
                val cards = folders.map { async(readers) { read(it) } }.awaitAll()
                Shelf(
                    id = id.orEmpty(),
                    name = names[id]?.ifEmpty { null },
                    isPhone = id == PHONE,
                    // What lies in the folder itself comes first
                    folders = cards.sortedWith(
                        compareBy<ShelfFolder> { !LocalMangaUrl.isLooseFiles(it.url) }
                            .thenComparing { a, b -> a.title.compareToCaseInsensitiveNaturalOrder(b.title) },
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

    private suspend fun read(folder: LocalMangaFolder): ShelfFolder {
        val files = folder.directory.file?.let { fileSystem.listManga(folder.url, it) }.orEmpty()
            .filter { !it.isHidden && (it.isDirectory || LocalSourceFileSystem.isLooseFile(it) || it.extension.lowercase() in archives) }
        // The first time it's shown, it may not have been read and have no cover yet
        val manga = getManga.await(folder.url, LocalSource.ID)?.takeIf { it.thumbnailUrl != null }
            ?: coverManager.findAddress(folder).let { cover ->
                val found = Manga.create().copy(
                    url = folder.url,
                    title = folder.title,
                    source = LocalSource.ID,
                    thumbnailUrl = cover,
                )
                networkToLocalManga(found).let { if (it.thumbnailUrl == null) it.copy(thumbnailUrl = cover) else it }
            }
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
        )
    }

    private companion object {
        const val PHONE = "phone"
        val archives = setOf("zip", "rar", "7z", "tar")
    }
}
