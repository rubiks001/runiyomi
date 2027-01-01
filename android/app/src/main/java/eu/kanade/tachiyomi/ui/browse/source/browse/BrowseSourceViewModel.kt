package eu.kanade.tachiyomi.ui.browse.source.browse

import android.content.res.Configuration
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.cachedIn
import androidx.paging.filter
import androidx.paging.map
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import eu.kanade.core.preference.asState
import eu.kanade.domain.manga.interactor.UpdateManga
import eu.kanade.domain.source.interactor.GetIncognitoState
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.domain.track.interactor.AddTracks
import eu.kanade.tachiyomi.data.cache.CoverCache
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.Filter as SourceModelFilter
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.util.removeCovers
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import runiyomi.local.LocalFolderActions
import runiyomi.local.LocalReader
import tachiyomi.core.common.preference.CheckboxState
import tachiyomi.core.common.preference.mapAsCheckboxState
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.interactor.SetMangaCategories
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.chapter.interactor.SetMangaDefaultChapterFlags
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.interactor.GetDuplicateLibraryManga
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.domain.manga.model.MangaWithChapterCount
import tachiyomi.domain.source.interactor.GetRemoteManga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.storage.service.StoragePreferences
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.io.LocalMangaFolder

@AssistedInject
class BrowseSourceViewModel(
    @Assisted private val sourceId: Long,
    @Assisted listingQuery: String?,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val sourceManager: SourceManager,
    sourcePreferences: SourcePreferences,
    private val libraryPreferences: LibraryPreferences,
    private val coverCache: CoverCache,
    private val getRemoteManga: GetRemoteManga,
    private val getDuplicateLibraryManga: GetDuplicateLibraryManga,
    private val getCategories: GetCategories,
    private val setMangaCategories: SetMangaCategories,
    private val setMangaDefaultChapterFlags: SetMangaDefaultChapterFlags,
    private val getManga: GetManga,
    private val updateManga: UpdateManga,
    private val addTracks: AddTracks,
    getIncognitoState: GetIncognitoState,
    private val localSource: LocalSource,
    localReader: LocalReader,
    private val localFolderActions: LocalFolderActions,
    storagePreferences: StoragePreferences,
) : ViewModel() {

    val state: StateFlow<BrowseSourceViewModel.State>
        field = MutableStateFlow<BrowseSourceViewModel.State>(State(Listing.valueOf(listingQuery)))

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(sourceId: Long, listingQuery: String?): BrowseSourceViewModel
    }

    /** How far the local folders are read, null if they are or for another source. */
    val localProgress: StateFlow<LocalReader.Progress?> =
        if (sourceId == LocalSource.ID) localReader.progress else MutableStateFlow(null)

    var displayMode by sourcePreferences.sourceDisplayMode.asState(viewModelScope)

    private val source: Source? get() = state.value.source

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val source = sourceManager.getOrStub(sourceId)

            state.update {
                var query: String? = null
                var listing = it.listing

                if (listing is Listing.Search) {
                    query = listing.query
                    listing = Listing.Search(query, source.getFilterList())
                } else if (source is LocalSource && listing == Listing.Popular && source.hasSavedFilters()) {
                    listing = Listing.Search(null, source.getFilterList())
                }

                it.copy(
                    source = source,
                    listing = listing,
                    filters = source.getFilterList(),
                    toolbarQuery = query,
                )
            }

            if (source is LocalSource) {
                merge(storagePreferences.localFolders.changes().drop(1), storagePreferences.showPhoneVideos.changes().drop(1))
                    .onEach { state.update { it.copy(filters = source.getFilterList()) } }
                    .launchIn(viewModelScope)
            }

            if (!getIncognitoState.await(source.id)) {
                sourcePreferences.lastUsedSource.set(source.id)
            }
        }
    }

    /**
     * Flow of Pager flow tied to [State.listing]
     */
    private val hideInLibraryItems = sourcePreferences.hideInLibraryItems.get()
    val mangaPagerFlowFlow = state.map { it.source to it.listing }
        .filter { (source, _) -> source != null }
        .map { (_, listing) -> listing }
        .distinctUntilChanged()
        // Adding or removing a folder changes which local manga there are
        .combine(storagePreferences.localFolders.changes().distinctUntilChanged()) { listing, _ -> listing }
        .combine(storagePreferences.showPhoneVideos.changes().distinctUntilChanged()) { listing, _ -> listing }
        .combine(storagePreferences.hiddenLocalManga.changes().distinctUntilChanged()) { listing, _ -> listing }
        .map { listing ->
            Pager(PagingConfig(pageSize = 25)) {
                getRemoteManga(sourceId, listing.query ?: "", listing.filters)
            }.flow.map { pagingData ->
                pagingData.map { manga ->
                    getManga.subscribe(manga.url, manga.source)
                        .map { it ?: manga }
                        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), manga)
                }
                    .filter { !hideInLibraryItems || !it.value.favorite }
            }
                .cachedIn(viewModelScope)
                .combine(localSource.deletedManga) { manga, deleted ->
                    if (sourceId == LocalSource.ID) manga.filter { it.value.url !in deleted } else manga
                }
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyFlow())

    /** Every folder of the local source that is listed, also those on pages that aren't loaded yet. */
    val localFolders: StateFlow<List<LocalMangaFolder>>
        field = MutableStateFlow<List<LocalMangaFolder>>(emptyList())

    /** Only once the first page is there, as this uses what was read for it. */
    fun findLocalFolders() {
        if (sourceId != LocalSource.ID) return
        findingFolders?.cancel()
        findingFolders = viewModelScope.launch(Dispatchers.IO) {
            val folders = try {
                when (val listing = state.value.listing) {
                    Listing.Popular -> localSource.findAll(isLatest = false, query = "", filters = null)
                    Listing.Latest -> localSource.findAll(isLatest = true, query = "", filters = null)
                    is Listing.Search -> localSource.findAll(false, listing.query.orEmpty(), listing.filters)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
                emptyList()
            }
            localSource.deletedManga.collect { deleted -> localFolders.value = folders.filter { it.url !in deleted } }
        }
    }

    private var findingFolders: Job? = null

    /** @param isRange to also take all those between this one and the last that was selected. */
    fun toggleSelection(url: String, isRange: Boolean = false) {
        state.update { state ->
            state.copy(selection = toggled(state.selection, url, isRange) { localFolders.value.map { it.url } })
        }
    }

    fun selectAll() = state.update { state -> state.copy(selection = localFolders.value.mapTo(LinkedHashSet()) { it.url }) }

    fun invertSelection() = state.update { state ->
        state.copy(selection = localFolders.value.map { it.url }.filterTo(LinkedHashSet()) { it !in state.selection })
    }

    fun clearSelection() = state.update { it.copy(selection = emptySet()) }

    private fun selectedFolders() = state.value.selection.let { selection -> localFolders.value.filter { it.url in selection } }

    fun addSelectedToLibrary() {
        val folders = selectedFolders()
        clearSelection()
        viewModelScope.launch(Dispatchers.IO) {
            val manga = folders.map { localFolderActions.mangaOf(it) }.filterNot { it.favorite }
            val duplicates = manga.singleOrNull()?.let { getDuplicateLibraryManga(it) }.orEmpty()
            when {
                manga.isEmpty() -> {}
                duplicates.isNotEmpty() -> setDialog(Dialog.AddDuplicateManga(manga.single(), duplicates))
                else -> addFavorites(manga)
            }
        }
    }

    fun askToDeleteSelected() {
        // What lies in the chosen folder itself isn't in one of its own
        val folders = selectedFolders().filterNot { it.isLooseFiles }
        if (folders.isNotEmpty()) setDialog(Dialog.DeleteFolders(folders))
    }

    /** Deletes the real folders. Only call this once the user has confirmed it. */
    fun deleteFolders(folders: List<LocalMangaFolder>) {
        clearSelection()
        localFolderActions.delete { folders.map { localFolderActions.mangaOf(it) } }
    }

    fun getColumnsPreference(orientation: Int): GridCells {
        val isLandscape = orientation == Configuration.ORIENTATION_LANDSCAPE
        val columns = if (isLandscape) {
            libraryPreferences.landscapeColumns
        } else {
            libraryPreferences.portraitColumns
        }.get()
        return if (columns == 0) GridCells.Adaptive(128.dp) else GridCells.Fixed(columns)
    }

    fun resetFilters() {
        val source = source ?: return
        // These stay from one visit to the next until now
        (source as? LocalSource)?.resetFilters()
        state.update { it.copy(filters = source.getFilterList()) }
    }

    fun setListing(listing: Listing) {
        state.update { it.copy(listing = listing, toolbarQuery = null, selection = emptySet()) }
    }

    fun setFilters(filters: FilterList) {
        state.update {
            it.copy(
                filters = filters,
            )
        }
    }

    fun search(query: String? = null, filters: FilterList? = null) {
        val input = state.value.listing as? Listing.Search
            ?: Listing.Search(query = null, filters = source?.getFilterList() ?: FilterList())

        state.update {
            it.copy(
                listing = input.copy(
                    query = query ?: input.query,
                    filters = filters ?: input.filters,
                ),
                toolbarQuery = query ?: input.query,
                selection = emptySet(),
            )
        }
    }

    fun searchGenre(genreName: String) {
        val defaultFilters = source?.getFilterList() ?: return
        var genreExists = false

        filter@ for (sourceFilter in defaultFilters) {
            if (sourceFilter is SourceModelFilter.Group<*>) {
                for (filter in sourceFilter.state) {
                    if (filter is SourceModelFilter<*> && filter.name.equals(genreName, true)) {
                        when (filter) {
                            is SourceModelFilter.TriState -> filter.state = 1
                            is SourceModelFilter.CheckBox -> filter.state = true
                            else -> {}
                        }
                        genreExists = true
                        break@filter
                    }
                }
            } else if (sourceFilter is SourceModelFilter.Select<*>) {
                val index = sourceFilter.values.filterIsInstance<String>()
                    .indexOfFirst { it.equals(genreName, true) }

                if (index != -1) {
                    sourceFilter.state = index
                    genreExists = true
                    break
                }
            }
        }

        state.update {
            val listing = if (genreExists) {
                Listing.Search(query = null, filters = defaultFilters)
            } else {
                Listing.Search(query = genreName, filters = defaultFilters)
            }
            it.copy(
                filters = defaultFilters,
                listing = listing,
                toolbarQuery = listing.query,
            )
        }
    }

    /**
     * Adds or removes a manga from the library.
     *
     * @param manga the manga to update.
     */
    fun changeMangaFavorite(manga: Manga) {
        appScope.launch {
            val update = if (manga.favorite) {
                manga.removeCovers(coverCache)
                MangaUpdate(manga.id) { favoriteAt = null }
            } else {
                setMangaDefaultChapterFlags.await(manga)
                addTracks.bindEnhancedTrackers(manga, sourceManager.getOrStub(manga.source))
                MangaUpdate(manga.id) { favoriteAt = Clock.System.now() }
            }

            updateManga.await(update)
        }
    }

    fun addFavorite(manga: Manga) = addFavorites(listOf(manga))

    private fun addFavorites(mangas: List<Manga>) {
        viewModelScope.launch {
            val categories = getCategories()
            val defaultCategoryId = libraryPreferences.defaultCategory.get()
            val defaultCategory = categories.find { it.id == defaultCategoryId.toLong() }

            when {
                // Default category set
                defaultCategory != null -> {
                    mangas.forEach {
                        moveMangaToCategories(it, defaultCategory)

                        changeMangaFavorite(it)
                    }
                }

                // Automatic 'Default' or no categories
                defaultCategoryId == 0 || categories.isEmpty() -> {
                    mangas.forEach {
                        moveMangaToCategories(it)

                        changeMangaFavorite(it)
                    }
                }

                // Choose a category
                else -> {
                    val preselectedIds = mangas.singleOrNull()?.let { getCategories.await(it.id) }.orEmpty().map { it.id }
                    setDialog(
                        Dialog.ChangeMangaCategory(
                            mangas,
                            categories.mapAsCheckboxState { it.id in preselectedIds },
                        ),
                    )
                }
            }
        }
    }

    /**
     * Get user categories.
     *
     * @return List of categories, not including the default category
     */
    suspend fun getCategories(): List<Category> {
        return getCategories.subscribe()
            .firstOrNull()
            ?.filterNot { it.isSystemCategory }
            .orEmpty()
    }

    suspend fun getDuplicateLibraryManga(manga: Manga): List<MangaWithChapterCount> {
        return getDuplicateLibraryManga.invoke(manga)
    }

    private fun moveMangaToCategories(manga: Manga, vararg categories: Category) {
        moveMangaToCategories(manga, categories.filter { it.id != 0L }.map { it.id })
    }

    fun moveMangaToCategories(manga: Manga, categoryIds: List<Long>) {
        viewModelScope.launch(Dispatchers.IO) {
            setMangaCategories.await(
                mangaId = manga.id,
                categoryIds = categoryIds.toList(),
            )
        }
    }

    fun openFilterSheet() {
        setDialog(Dialog.Filter)
    }

    fun setDialog(dialog: Dialog?) {
        state.update { it.copy(dialog = dialog) }
    }

    fun setToolbarQuery(query: String?) {
        state.update { it.copy(toolbarQuery = query) }
    }

    sealed class Listing(open val query: String?, open val filters: FilterList) {
        data object Popular : Listing(query = GetRemoteManga.QUERY_POPULAR, filters = FilterList())
        data object Latest : Listing(query = GetRemoteManga.QUERY_LATEST, filters = FilterList())
        data class Search(
            override val query: String?,
            override val filters: FilterList,
        ) : Listing(query = query, filters = filters)

        companion object {
            fun valueOf(query: String?): Listing {
                return when (query) {
                    GetRemoteManga.QUERY_POPULAR -> Popular
                    GetRemoteManga.QUERY_LATEST -> Latest
                    else -> Search(query = query, filters = FilterList()) // filters are filled in later
                }
            }
        }
    }

    sealed interface Dialog {
        data object Filter : Dialog
        data class RemoveManga(val manga: Manga) : Dialog
        data class AddDuplicateManga(val manga: Manga, val duplicates: List<MangaWithChapterCount>) : Dialog
        data class DeleteFolders(val folders: List<LocalMangaFolder>) : Dialog
        data class ChangeMangaCategory(
            val mangas: List<Manga>,
            val initialSelection: List<CheckboxState.State<Category>>,
        ) : Dialog
        data class Migrate(val target: Manga, val current: Manga) : Dialog
    }

    @Immutable
    data class State(
        val listing: Listing,
        val source: Source? = null,
        val filters: FilterList = FilterList(),
        val toolbarQuery: String? = null,
        val dialog: Dialog? = null,
        /** Addresses of the local folders that are selected, the last one last. */
        val selection: Set<String> = emptySet(),
    ) {
        val isUserQuery get() = listing is Listing.Search && !listing.query.isNullOrEmpty()
    }
}

/** [selection] after [url] was tapped, or held down for a range from the one before. [all] of them are in their order. */
internal fun toggled(selection: Set<String>, url: String, isRange: Boolean, all: () -> List<String>): Set<String> {
    if (!isRange || selection.isEmpty()) return if (url in selection) selection - url else selection + url
    val urls = all()
    val from = urls.indexOf(selection.last())
    val to = urls.indexOf(url)
    if (from == -1 || to == -1) return selection + url
    val range = if (from <= to) urls.subList(from, to + 1) else urls.subList(to, from + 1).asReversed()
    return selection - url + range
}
