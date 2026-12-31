package runiyomi.local

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import eu.kanade.tachiyomi.util.lang.compareToCaseInsensitiveNaturalOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.source.local.LocalSource

@AssistedInject
class RearrangeChaptersViewModel(
    @Assisted private val mangaId: Long,
    private val mangaRepository: MangaRepository,
    private val chapterRepository: ChapterRepository,
    private val localSource: LocalSource,
    private val manageLocalManga: ManageLocalManga,
    // Saving goes on if the screen is closed
    @AppCoroutineScope private val appScope: CoroutineScope,
) : ViewModel() {

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(mangaId: Long): RearrangeChaptersViewModel
    }

    /** @param chapters from first to last, null while loading. */
    data class State(val chapters: List<Chapter>? = null, val isRearranged: Boolean = false)

    val state: StateFlow<State>
        field = MutableStateFlow(State())

    private val saving = Mutex()

    init {
        viewModelScope.launch(Dispatchers.IO) { load() }
    }

    private suspend fun load() {
        val manga = mangaRepository.getMangaById(mangaId)
        state.value = State(
            chapters = chapterRepository.getChapterByMangaId(mangaId).sortedByDescending { it.sourceOrder },
            isRearranged = localSource.chapterOrders.get(manga.url) != null,
        )
    }

    fun move(from: Int, to: Int) {
        val chapters = state.value.chapters?.toMutableList() ?: return
        if (from !in chapters.indices || to !in chapters.indices || from == to) return
        chapters.add(to, chapters.removeAt(from))
        state.value = State(chapters, isRearranged = true)
    }

    fun sortByName() = arrange { chapters ->
        chapters.sortedWith { a, b -> a.name.compareToCaseInsensitiveNaturalOrder(b.name) }
    }

    fun sortByDate() = arrange { chapters -> chapters.sortedBy { it.dateUpload } }

    fun reverse() = arrange { it.reversed() }

    private fun arrange(change: (List<Chapter>) -> List<Chapter>) {
        state.update { State(it.chapters?.let(change), isRearranged = true) }
        save()
    }

    /** Called once the user lets go of a chapter. */
    fun save() {
        val current = state.value.takeIf { it.isRearranged } ?: return
        save(current.chapters?.map { it.url.substringAfter('/') } ?: return)
    }

    fun reset() = save(null)

    private fun save(names: List<String>?) {
        appScope.launch(Dispatchers.IO) {
            // One after the other, so the last one stays
            saving.withLock {
                try {
                    manageLocalManga.setChapterOrder(mangaRepository.getMangaById(mangaId), names)
                    if (names == null) load()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logcat(LogPriority.ERROR, e)
                }
            }
        }
    }
}
