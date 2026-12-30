package runiyomi.trash

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import eu.kanade.tachiyomi.util.lang.compareToCaseInsensitiveNaturalOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import runiyomi.trash.TrashedItem.Kind
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class TrashViewModel(
    private val trash: Trash,
    preferences: TrashPreferences,
    @AppCoroutineScope private val appScope: CoroutineScope,
) : ViewModel() {

    enum class Sort(val label: StringResource) {
        NEWEST(MR.strings.trash_sort_newest),
        OLDEST(MR.strings.trash_sort_oldest),
        LARGEST(MR.strings.trash_sort_largest),
        NAME(MR.strings.trash_sort_name),
    }

    /**
     * @param items null while loading.
     * @param sizes by the key of the item, filled in one after the other.
     * @param kind the only one to show, or null for all of them.
     * @param isWorking whether something is being restored or deleted.
     */
    data class State(
        val items: List<Trashed>? = null,
        val sizes: Map<String, Long> = emptyMap(),
        val kind: Kind? = null,
        val sort: Sort = Sort.NEWEST,
        val selection: Set<String> = emptySet(),
        val isWorking: Boolean = false,
    ) {
        val kinds: List<Kind> = items.orEmpty().map { it.item.kind }.distinct().sorted()

        val shown: List<Trashed> = items.orEmpty()
            .filter { kind == null || it.item.kind == kind }
            .sortedWith(
                when (sort) {
                    Sort.NEWEST -> compareByDescending<Trashed> { it.deletedAt }.then(byName)
                    Sort.OLDEST -> compareBy<Trashed> { it.deletedAt }.then(byName)
                    Sort.LARGEST -> compareByDescending<Trashed> { sizes[it.key] ?: 0 }.then(byName)
                    Sort.NAME -> byName
                },
            )

        val selected: List<Trashed> get() = shown.filter { it.key in selection }

        private companion object {
            val byName = Comparator<Trashed> { a, b ->
                a.item.title.compareToCaseInsensitiveNaturalOrder(b.item.title)
            }
        }
    }

    val state: StateFlow<State>
        field = MutableStateFlow(State())

    val keepDays: Int = preferences.keepDays.get()

    private val eventChannel = Channel<StringResource>(Channel.UNLIMITED)
    val messages: Flow<StringResource> = eventChannel.receiveAsFlow()

    private var measuring: Job? = null

    init {
        viewModelScope.launch { load() }
        // Undoing can also take something out
        trash.taken.drop(1).onEach { load() }.launchIn(viewModelScope)
    }

    private suspend fun load() {
        val items = try {
            trash.list()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
            eventChannel.send(MR.strings.trash_load_failed)
            state.value.items.orEmpty()
        }
        val keys = items.mapTo(mutableSetOf()) { it.key }
        state.update { state ->
            state.copy(
                items = items,
                selection = state.selection intersect keys,
                kind = state.kind?.takeIf { kind -> items.any { it.item.kind == kind } },
            )
        }
        measuring?.cancel()
        measuring = viewModelScope.launch {
            items.filter { it.key !in state.value.sizes }.forEach { trashed ->
                val size = try {
                    trash.getSize(trashed)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logcat(LogPriority.WARN, e)
                    return@forEach
                }
                state.update { it.copy(sizes = it.sizes + (trashed.key to size)) }
            }
        }
    }

    suspend fun getPreview(trashed: Trashed): Uri? = try {
        trash.getPreview(trashed)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logcat(LogPriority.WARN, e)
        null
    }

    fun show(kind: Kind?) = state.update { it.copy(kind = kind, selection = emptySet()) }

    fun sort(sort: Sort) = state.update { it.copy(sort = sort) }

    fun toggle(trashed: Trashed) = state.update {
        it.copy(selection = if (trashed.key in it.selection) it.selection - trashed.key else it.selection + trashed.key)
    }

    fun selectAll() = state.update { state ->
        val keys = state.shown.mapTo(mutableSetOf()) { it.key }
        state.copy(selection = if (state.selection.containsAll(keys)) emptySet() else keys)
    }

    fun clearSelection() = state.update { it.copy(selection = emptySet()) }

    fun restore(items: List<Trashed>) = change(
        success = MR.strings.trash_restored,
        failure = MR.strings.trash_restore_failed,
    ) { trash.restore(items) }

    /** Only call this once the user has confirmed it. */
    fun deleteForever(items: List<Trashed>) = change(failure = MR.strings.local_delete_failed) {
        trash.deleteForever(items)
    }

    /** Only call this once the user has confirmed it. */
    fun empty() = change(failure = MR.strings.local_delete_failed) { trash.empty() }

    private fun change(success: StringResource? = null, failure: StringResource, block: suspend () -> Boolean) {
        if (state.value.isWorking) return
        state.update { it.copy(isWorking = true, selection = emptySet()) }
        viewModelScope.launch {
            try {
                // Finishes even if the screen is closed
                val succeeded = appScope.async {
                    try {
                        block()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logcat(LogPriority.ERROR, e)
                        false
                    }
                }.await()
                (if (succeeded) success else failure)?.let { eventChannel.send(it) }
                load()
            } finally {
                state.update { it.copy(isWorking = false) }
            }
        }
    }
}
