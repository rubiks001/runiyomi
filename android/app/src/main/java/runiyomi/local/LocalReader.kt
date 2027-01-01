package runiyomi.local

import android.content.Context
import android.os.SystemClock
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import mihon.domain.source.interactor.UpdateMangaFromRemote
import runiyomi.notify.LongJobs
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.interactor.GetMangaByUrlAndSourceId
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.domain.storage.service.StoragePreferences
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.io.LocalFolderIndex
import tachiyomi.source.local.io.LocalMangaFolder
import tachiyomi.source.local.io.LocalSourceFileSystem
import java.io.File

/**
 * Reads the local folders by itself when the app opens: what's in them, their covers and their chapters. Only those
 * that changed since the last time are looked into, so it's usually over before anyone notices.
 */
@Inject
@SingleIn(AppScope::class)
class LocalReader(
    private val context: Context,
    private val fileSystem: LocalSourceFileSystem,
    private val source: LocalSource,
    private val getManga: GetMangaByUrlAndSourceId,
    private val updateManga: UpdateMangaFromRemote,
    private val preferences: StoragePreferences,
    private val jobs: LongJobs,
    storageManager: StorageManager,
    @AppCoroutineScope private val scope: CoroutineScope,
) {

    data class Progress(val done: Int, val total: Int, val title: String)

    /** Null while there's nothing to read. */
    val progress: StateFlow<Progress?>
        field = MutableStateFlow<Progress?>(null)

    private val index by lazy { LocalFolderIndex(File(context.filesDir, "local-read.jsonl")) }
    private val requests = Channel<Unit>(Channel.CONFLATED)
    private var lastStart = 0L

    @Volatile
    private var isStopped = false

    init {
        scope.launch(Dispatchers.IO) { for (request in requests) read() }
        storageManager.changes
            .onEach { requests.send(Unit) }
            .launchIn(scope)
        combine(preferences.localFolders.changes(), preferences.showPhoneVideos.changes()) { a, b -> a to b }
            .distinctUntilChanged()
            .drop(1)
            .onEach { requests.send(Unit) }
            .launchIn(scope)
    }

    /** Coming back to the app after a moment isn't a reason to look again. */
    fun start() {
        val now = SystemClock.elapsedRealtime()
        if (lastStart != 0L && now - lastStart < PAUSE) return
        lastStart = now
        requests.trySend(Unit)
    }

    /** What's left is read when the app opens the next time. */
    fun stop() {
        isStopped = true
    }

    private suspend fun read() {
        isStopped = false
        try {
            readChanged()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Couldn't read the local folders" }
        } finally {
            progress.value = null
            jobs.finish(LongJobs.Kind.READING)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun readChanged() {
        val changed = fileSystem.getMangaFolders()
            .filterNot { index.isKnown(it.key, it.date) }
            // As in the list, so the covers at the top come first
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
        changed.forEachIndexed { i, folder ->
            // The user chose other folders, so what's left here may not matter anymore
            if (isStopped || !requests.isEmpty) return
            progress.value = Progress(i, changed.size, folder.title)
            jobs.show(LongJobs.Kind.READING, LongJobs.Job(i / changed.size.toFloat(), folder.title, ::stop))
            try {
                read(folder)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "Couldn't read ${folder.title}" }
            }
            // Also if it failed, as it would fail again every time the app opens until something changes in it
            index.get(folder.key, folder.dateAfterReading()) { null }
            yield()
        }
    }

    private suspend fun read(folder: LocalMangaFolder) {
        source.hasEpisodes(folder.url)
        val known = getManga.await(folder.url, LocalSource.ID)
        if (known != null) {
            updateManga(source, known, fetchDetails = !known.initialized, fetchChapters = true).getOrThrow()
        } else {
            // Makes the cover, and remembers what the files say about themselves for when it's opened
            val manga = SManga.create().apply {
                url = folder.url
                title = folder.title
            }
            source.getMangaUpdate(manga, emptyList(), fetchDetails = true, fetchChapters = true)
        }
    }

    private val LocalMangaFolder.key get() = if (isLooseFiles) "${directory.uri}/*" else directory.uri.toString()

    // Not every storage app knows the date, those are only read once
    private val LocalMangaFolder.date get() = directory.lastModified.coerceAtLeast(1)

    /** Saving a cover in the folder changes its date, and that isn't something new to read. */
    private fun LocalMangaFolder.dateAfterReading(): Long =
        if (isLooseFiles) date else directory.file?.lastModified()?.coerceAtLeast(date) ?: date

    private companion object {
        const val PAUSE = 60_000L
    }
}
