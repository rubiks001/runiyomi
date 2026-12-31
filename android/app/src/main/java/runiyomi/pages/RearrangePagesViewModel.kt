package runiyomi.pages

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.ui.reader.loader.ArchivePageLoader
import eu.kanade.tachiyomi.ui.reader.loader.DirectoryPageLoader
import eu.kanade.tachiyomi.ui.reader.loader.PageLoader
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.core.archive.archiveReader
import mihon.core.metro.AppCoroutineScope
import runiyomi.local.ChapterEditor
import runiyomi.local.ManageLocalManga
import runiyomi.trash.Trash
import runiyomi.video.VideoPreview
import runiyomi.video.videoCacheDir
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.io.Format
import tachiyomi.source.local.io.LocalMangaUrl
import kotlin.math.max

@AssistedInject
class RearrangePagesViewModel(
    @Assisted private val chapterUrl: String,
    private val context: Context,
    private val localSource: LocalSource,
    private val pageOrders: PageOrders,
    private val readerPreferences: ReaderPreferences,
    private val mangaRepository: MangaRepository,
    private val manageLocalManga: ManageLocalManga,
    private val trash: Trash,
    // Deleting goes on if the screen is closed
    @AppCoroutineScope private val appScope: CoroutineScope,
) : ViewModel() {

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(chapterUrl: String): RearrangePagesViewModel
    }

    /** @param pages null while loading, empty if this chapter's pages can't be rearranged. */
    data class State(
        val pages: List<ReaderPage>? = null,
        val isRearranged: Boolean = false,
        val canDelete: Boolean = false,
    ) {
        val canReset = isRearranged || pages.orEmpty().any { it.joined != null }
    }

    val state: StateFlow<State>
        field = MutableStateFlow(State())

    /** Something for every time that not all pages could be deleted. */
    val deleteFailed = Channel<Unit>(Channel.BUFFERED)

    @Volatile
    private var loader: PageLoader? = null

    // Whoever reads pages holds one of these, so that a file is only closed once nobody reads it any more
    private val readers = Semaphore(MAX_READERS)

    @Volatile
    private var isCleared = false

    private val thumbnails = object : LruCache<String, Bitmap>(THUMBNAILS_BYTES) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    init {
        viewModelScope.launch {
            load()
            // Pages can come back while this is open
            trash.taken.drop(1).collect { reopen() }
        }
    }

    private suspend fun load() {
        val ownOrder = pageOrders.get(chapterUrl)
        val pages = read {
            try {
                val loader = loader ?: createLoader().also { loader = it }
                val arranger = readerPreferences.pageArranger(ownOrder)
                loader?.getPages().orEmpty().let { pages ->
                    // The loader keeps the usual order, so the same one works again after a reset
                    arranger.arrange(pages) { PageArranger.Info(it.fileName.orEmpty(), it.fileDate, it.fileSize) }
                        .let { joinPages(it, pageOrders.getJoins(chapterUrl)) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
                emptyList()
            }
        } ?: return
        val canDelete = loader is DirectoryPageLoader || ChapterEditor.canEdit(chapterUrl)
        state.value = State(pages, ownOrder != null, canDelete)
    }

    /** @return null if the screen was closed. */
    private suspend fun <T> read(block: suspend () -> T): T? = withContext(Dispatchers.IO) {
        readers.withPermit { if (isCleared) null else block() }
    }

    private fun createLoader(): PageLoader? {
        val chapter = SChapter.create().apply { url = chapterUrl }
        return when (val format = localSource.getFormat(chapter)) {
            is Format.Directory -> DirectoryPageLoader(
                context = context,
                file = format.file,
                skipCover = chapterUrl.endsWith("/${LocalMangaUrl.LOOSE_PAGES}"),
            )
            is Format.Archive -> ArchivePageLoader(format.file.archiveReader(context), context.videoCacheDir)
            // Their order is part of the book, and a video is a single page
            is Format.Epub, is Format.Video -> null
        }
    }

    fun move(from: Int, to: Int) {
        val pages = state.value.pages?.toMutableList() ?: return
        if (from !in pages.indices || to !in pages.indices || from == to) return
        pages.add(to, pages.removeAt(from))
        state.update { it.copy(pages = pages, isRearranged = true) }
    }

    /** Called once the user lets go, as saving for every place a page passes would be a waste. */
    fun save() {
        val current = state.value
        if (!current.isRearranged) return
        val names = current.pages.orEmpty().flatMap { it.fileNames }
        viewModelScope.launch(Dispatchers.IO) { pageOrders.set(chapterUrl, names) }
    }

    /** Shows the [selected] pages as one, in the place of the first of them. */
    fun join(selected: Set<String>, layout: JoinLayout) {
        val pages = state.value.pages ?: return
        val joining = pages.filter { it.fileName in selected && it.canJoin }
        if (joining.size < 2) return
        val first = pages.indexOf(joining.first())
        // A page that was joined already brings all of its pages along
        val parts = joining.flatMap { it.joined?.pages ?: listOf(it) }
        val isMoved = joining.indices.any { pages.getOrNull(first + it) !== joining[it] }
        val joined = joinedPage(parts, layout)
        state.update { current ->
            current.copy(
                pages = pages.mapNotNull { page ->
                    if (page === joining.first()) joined else page.takeIf { it !in joining }
                },
                isRearranged = current.isRearranged || isMoved,
            )
        }
        val names = joined.fileNames
        viewModelScope.launch(Dispatchers.IO) { pageOrders.join(chapterUrl, names, layout) }
        save()
    }

    fun separate(selected: Set<String>) {
        val pages = state.value.pages ?: return
        val names = pages.filter { it.fileName in selected && it.joined != null }.flatMap { it.fileNames }
        if (names.isEmpty()) return
        state.update { current ->
            current.copy(
                pages = pages.flatMap { page ->
                    page.joined?.pages?.takeIf { page.fileName in selected } ?: listOf(page)
                },
            )
        }
        viewModelScope.launch(Dispatchers.IO) { pageOrders.separate(chapterUrl, names) }
    }

    /** Deletes the files of the [selected] pages. Only call this once the user has confirmed it. */
    fun delete(selected: Set<String>) {
        val pages = state.value.pages ?: return
        val names = pages.filter { it.fileName in selected }.flatMap { it.fileNames }
        // Always leaves a page, as a chapter without any would be of no use
        if (names.isEmpty() || pages.all { it.fileName in selected }) return
        viewModelScope.launch {
            val isDeleted = appScope.async(Dispatchers.IO) {
                try {
                    val mangaUrl = LocalMangaUrl.splitChapter(chapterUrl)!!.first
                    val manga = mangaRepository.getMangaByUrlAndSourceId(mangaUrl, LocalSource.ID)!!
                    manageLocalManga.deletePages(manga, chapterUrl, names)
                } catch (e: Exception) {
                    logcat(LogPriority.ERROR, e)
                    false
                }
            }.await()
            if (!isDeleted) deleteFailed.send(Unit)
            reopen()
        }
    }

    /** Opens the files again, as an archive is a new one after deleting some of it. */
    private suspend fun reopen() {
        withContext(Dispatchers.IO) {
            repeat(MAX_READERS) { readers.acquire() }
            try {
                loader?.recycle()
                loader = null
            } finally {
                repeat(MAX_READERS) { readers.release() }
            }
        }
        if (!isCleared) load()
    }

    fun reset() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { pageOrders.remove(chapterUrl) }
            load()
        }
    }

    /** A small version of the page, or null if this phone can't show it. */
    suspend fun getThumbnail(page: ReaderPage): Bitmap? {
        val key = page.fileNames.joinToString("/") + page.joined?.layout
        return thumbnails.get(key) ?: read { readThumbnail(page)?.also { thumbnails.put(key, it) } }
    }

    private suspend fun readThumbnail(page: ReaderPage): Bitmap? {
        return try {
            val video = page.video
            if (video != null) VideoPreview.read(context, video.open()).frame else decode(page)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e)
            null
        }
    }

    private fun decode(page: ReaderPage): Bitmap? {
        val open = page.stream ?: return null
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, size) }
        val options = BitmapFactory.Options().apply {
            inSampleSize = max(1, size.outWidth / THUMBNAIL_WIDTH)
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return open().use { BitmapFactory.decodeStream(it, null, options) }
    }

    override fun onCleared() {
        isCleared = true
        // The screen's own scope has ended by now
        CoroutineScope(Dispatchers.IO).launch {
            repeat(MAX_READERS) { readers.acquire() }
            loader?.recycle()
        }
    }

    private companion object {
        const val MAX_READERS = 3
        const val THUMBNAIL_WIDTH = 240
        const val THUMBNAILS_BYTES = 24 * 1024 * 1024
    }
}
