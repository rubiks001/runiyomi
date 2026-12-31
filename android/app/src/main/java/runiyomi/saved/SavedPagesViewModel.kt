package runiyomi.saved

import android.content.IntentSender
import android.net.Uri
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import okio.BufferedSource
import runiyomi.trash.Trash
import runiyomi.trash.TrashPreferences
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class SavedPagesViewModel(
    private val savedPages: SavedPages,
    val preferences: SavedPagesPreferences,
    private val trash: Trash,
    private val trashPreferences: TrashPreferences,
) : ViewModel() {

    private val internalState = MutableStateFlow(InternalState())

    val state: StateFlow<State> = combine(
        internalState,
        preferences.sort.changes(),
        preferences.groupByManga.changes(),
    ) { state, sort, byManga ->
        val groups = state.pages.orEmpty().toGroups(sort, byManga, state.query)
        State(
            isLoading = state.pages == null,
            isEmpty = state.pages?.isEmpty() == true,
            groups = groups,
            query = state.query,
            selection = state.selection,
            viewing = state.viewing,
            editing = state.editing,
            isSaving = state.isSaving,
        )
    }
        .stateIn(viewModelScope, SharingStarted.Eagerly, State())

    private val eventChannel = Channel<Event>(Channel.UNLIMITED)
    val events: Flow<Event> = eventChannel.receiveAsFlow()

    /** What to do again once the user allows it in Android's own dialog. */
    private var waitingForAccess: (suspend () -> Unit)? = null

    /** What to do if the user doesn't. */
    private var ifRefused: (suspend () -> Unit)? = null

    init {
        // Undoing a deletion brings pictures back while this is open
        trash.taken.drop(1).onEach { reload() }.launchIn(viewModelScope)
    }

    fun load() {
        viewModelScope.launch { reload() }
    }

    private suspend fun reload() {
        val pages = try {
            withContext(Dispatchers.IO) { savedPages.list() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
            eventChannel.send(Event.Message(MR.strings.saved_pages_load_failed))
            internalState.value.pages.orEmpty()
        }
        val uris = pages.mapTo(mutableSetOf()) { it.uri }
        internalState.update {
            it.copy(
                pages = pages,
                selection = it.selection intersect uris,
                viewing = it.viewing?.takeIf { pages.isNotEmpty() },
                editing = it.editing?.takeIf { uri -> uri in uris },
            )
        }
    }

    fun search(query: String?) = internalState.update { it.copy(query = query) }

    fun view(page: SavedPage?) = internalState.update { it.copy(viewing = page?.uri) }

    fun edit(page: SavedPage) = internalState.update { it.copy(editing = page.uri) }

    fun closeEditor() = internalState.update { it.copy(editing = null) }

    fun toggle(page: SavedPage) = internalState.update {
        it.copy(selection = if (page.uri in it.selection) it.selection - page.uri else it.selection + page.uri)
    }

    /** Selects all of [pages], or none of them if they already are. */
    fun toggleAll(pages: List<SavedPage>) = internalState.update {
        val uris = pages.mapTo(mutableSetOf()) { page -> page.uri }
        it.copy(selection = if (it.selection.containsAll(uris)) it.selection - uris else it.selection + uris)
    }

    fun invertSelection() = internalState.update {
        val shown = state.value.groups.flatMap { group -> group.pages }.mapTo(mutableSetOf()) { page -> page.uri }
        it.copy(selection = shown - it.selection)
    }

    fun clearSelection() = internalState.update { it.copy(selection = emptySet()) }

    suspend fun read(page: SavedPage): BufferedSource = withContext(Dispatchers.IO) { savedPages.read(page) }

    suspend fun openForEditing(page: SavedPage): EditablePage =
        withContext(Dispatchers.IO) { savedPages.openForEditing(page) }

    fun shareUris(pages: List<SavedPage>): List<Uri> = pages.map(savedPages::shareUri)

    /** Deletes the real images, which go to the trash. Only call this once the user has confirmed it. */
    fun delete(pages: List<SavedPage>) {
        viewModelScope.launch {
            val copies = try {
                if (trashPreferences.isEnabled.get()) trash.copyPictures(pages) else null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
                eventChannel.send(Event.Message(MR.strings.local_delete_failed))
                return@launch
            }
            // What couldn't be copied stays, as it would be gone for good
            val (copied, others) = pages.partition { copies == null || it in copies }
            delete(copied, copies, alreadyFailed = others)
        }
    }

    private suspend fun delete(pages: List<SavedPage>, copies: Trash.Copies?, alreadyFailed: List<SavedPage>) {
        val failed = deleteOwn(pages)
        val failedPages = alreadyFailed + failed.pages
        val deleted = pages - failed.pages.toSet() - failed.needingAccess.toSet()
        if (failed.needingAccess.isEmpty()) {
            finishDeleting(failedPages, deleted, copies)
            return
        }
        val isAsking = askForAccess(
            failed.needingAccess,
            toDelete = true,
            failed.cause!!,
            ifRefused = { finishDeleting(failedPages, deleted, copies) },
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                // The dialog has deleted them already. Trying again would only ask for access to nothing.
                finishDeleting(failedPages, deleted + failed.needingAccess, copies)
            } else {
                val stillFailed = deleteOwn(failed.needingAccess).let { it.pages + it.needingAccess }
                finishDeleting(failedPages + stillFailed, deleted + (failed.needingAccess - stillFailed.toSet()), copies)
            }
        }
        if (isAsking) reload() else finishDeleting(failedPages, deleted, copies)
    }

    private class Failed(
        val pages: List<SavedPage>,
        val needingAccess: List<SavedPage>,
        val cause: SecurityException?,
    )

    private suspend fun deleteOwn(pages: List<SavedPage>): Failed = withContext(Dispatchers.IO) {
        val failed = mutableListOf<SavedPage>()
        val needingAccess = mutableListOf<SavedPage>()
        var cause: SecurityException? = null
        pages.forEach { page ->
            try {
                savedPages.delete(page)
            } catch (e: SecurityException) {
                needingAccess += page
                cause = cause ?: e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
                failed += page
            }
        }
        Failed(failed, needingAccess, cause)
    }

    private suspend fun finishDeleting(failed: List<SavedPage>, deleted: List<SavedPage>, copies: Trash.Copies?) {
        if (copies != null) trash.keepCopies(copies, deleted)
        clearSelection()
        reload()
        if (failed.isNotEmpty()) eventChannel.send(Event.Message(MR.strings.local_delete_failed))
    }

    fun rename(page: SavedPage, title: String) = change(page, MR.strings.saved_pages_rename_failed) {
        savedPages.rename(page, title)
    }

    fun replace(page: SavedPage, edit: PageEdit) = change(page, MR.strings.saved_pages_edit_failed) {
        savedPages.replace(page, edit)
        closeEditor()
        eventChannel.send(Event.Edited(MR.strings.saved_pages_replaced))
    }

    fun saveCopy(page: SavedPage, edit: PageEdit) = change(page, MR.strings.saved_pages_edit_failed) {
        savedPages.saveCopy(page, edit)
        closeEditor()
        eventChannel.send(Event.Edited(MR.strings.saved_pages_copy_saved))
    }

    private fun change(
        page: SavedPage,
        failure: StringResource,
        mayAsk: Boolean = true,
        block: suspend () -> Unit,
    ) {
        // Two edits at once could write to the same image
        if (internalState.value.isSaving) return
        internalState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { block() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: NameTakenException) {
                eventChannel.send(Event.Message(MR.strings.saved_pages_name_taken))
            } catch (e: SecurityException) {
                logcat(LogPriority.ERROR, e)
                if (mayAsk) {
                    askForAccess(listOf(page), toDelete = false, e) { change(page, failure, mayAsk = false, block) }
                } else {
                    eventChannel.send(Event.Message(failure))
                }
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
                eventChannel.send(Event.Message(failure))
            } catch (e: OutOfMemoryError) {
                logcat(LogPriority.ERROR, e)
                eventChannel.send(Event.Message(MR.strings.saved_pages_too_large))
            } finally {
                internalState.update { it.copy(isSaving = false) }
            }
            reload()
        }
    }

    private suspend fun askForAccess(
        pages: List<SavedPage>,
        toDelete: Boolean,
        cause: SecurityException,
        ifRefused: suspend () -> Unit = {},
        afterwards: suspend () -> Unit,
    ): Boolean {
        val request = withContext(Dispatchers.IO) { savedPages.requestAccess(pages, toDelete, cause) }
        if (request == null) {
            eventChannel.send(Event.Message(MR.strings.saved_pages_no_access))
        } else {
            waitingForAccess = afterwards
            this.ifRefused = ifRefused
            eventChannel.send(Event.AskForAccess(request))
        }
        return request != null
    }

    fun onAccessResult(isAllowed: Boolean) {
        val action = (if (isAllowed) waitingForAccess else ifRefused) ?: return
        waitingForAccess = null
        ifRefused = null
        viewModelScope.launch { action() }
    }

    sealed interface Event {
        data class Message(val text: StringResource) : Event

        data class Edited(val text: StringResource) : Event

        data class AskForAccess(val request: IntentSender) : Event
    }

    private data class InternalState(
        val pages: List<SavedPage>? = null,
        val query: String? = null,
        val selection: Set<String> = emptySet(),
        val viewing: String? = null,
        val editing: String? = null,
        val isSaving: Boolean = false,
    )

    /**
     * @param isEmpty whether nothing is saved at all, instead of nothing matching the search.
     * @param viewing the uri of the image that is open.
     * @param editing the uri of the image that is being cropped or turned.
     * @param isSaving whether a change to an image is being written.
     */
    data class State(
        val isLoading: Boolean = true,
        val isEmpty: Boolean = false,
        val groups: List<SavedPageGroup> = emptyList(),
        val query: String? = null,
        val selection: Set<String> = emptySet(),
        val viewing: String? = null,
        val editing: String? = null,
        val isSaving: Boolean = false,
    ) {
        /** In the order they're shown. */
        val pages: List<SavedPage> = groups.flatMap { it.pages }

        val selected: List<SavedPage> get() = pages.filter { it.uri in selection }
    }
}
