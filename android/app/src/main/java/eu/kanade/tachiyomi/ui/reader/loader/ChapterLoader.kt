package eu.kanade.tachiyomi.ui.reader.loader

import android.content.Context
import eu.kanade.domain.chapter.model.toSChapter
import eu.kanade.tachiyomi.data.cache.ChapterCache
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mihon.app.di.appGraph
import mihon.core.archive.archiveReader
import mihon.core.archive.epubReader
import runiyomi.local.ChapterEditor
import runiyomi.pages.PageArranger
import runiyomi.pages.PageJoin
import runiyomi.pages.joinPages
import runiyomi.video.VideoPageLoader
import runiyomi.video.videoCacheDir
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.model.StubSource
import tachiyomi.i18n.MR
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.io.Format
import tachiyomi.source.local.io.LocalMangaUrl

/**
 * Loader used to retrieve the [PageLoader] for a given chapter.
 */
class ChapterLoader(
    private val context: Context,
    private val downloadManager: DownloadManager,
    private val downloadProvider: DownloadProvider,
    private val chapterCache: ChapterCache,
    private val appScope: CoroutineScope,
    private val canLoadAhead: () -> Boolean,
    private val getOwner: (Chapter) -> Pair<Manga, Source>,
    private val getArranger: (chapterUrl: String) -> PageArranger,
    private val getJoins: (chapterUrl: String) -> List<PageJoin>,
) {

    /**
     * Assigns the chapter's page loader and loads the its pages. Returns immediately if the chapter
     * is already loaded.
     */
    suspend fun loadChapter(chapter: ReaderChapter) {
        if (chapterIsReady(chapter)) {
            return
        }

        chapter.state = ReaderChapter.State.Loading
        withContext(Dispatchers.IO) {
            logcat { "Loading pages for ${chapter.chapter.name}" }
            try {
                val loader = getPageLoader(chapter)
                chapter.pageLoader = loader

                val pages = loader.getPages()
                    .let { pages ->
                        val canJoin = loader is DirectoryPageLoader || loader is ArchivePageLoader
                        if (canJoin) joinPages(pages, getJoins(chapter.chapter.url)) else pages
                    }
                    .onEach { it.chapter = chapter }

                if (pages.isEmpty()) {
                    throw Exception(context.stringResource(MR.strings.page_list_empty_error))
                }

                // If the chapter is partially read, set the starting page to the last the user read
                // otherwise use the requested page.
                if (!chapter.chapter.read) {
                    chapter.requestedPage = chapter.chapter.lastPageRead
                }

                chapter.state = ReaderChapter.State.Loaded(pages)
            } catch (e: Throwable) {
                chapter.state = ReaderChapter.State.Error(e)
                throw e
            }
        }
    }

    /**
     * Checks [chapter] to be loaded based on present pages and loader in addition to state.
     */
    private fun chapterIsReady(chapter: ReaderChapter): Boolean {
        return chapter.state is ReaderChapter.State.Loaded && chapter.pageLoader != null
    }

    /**
     * Returns the page loader to use for this [chapter].
     */
    private suspend fun getPageLoader(chapter: ReaderChapter): PageLoader {
        val dbChapter = chapter.chapter
        val (manga, source) = getOwner(dbChapter)
        val isDownloaded = downloadManager.isChapterDownloadedOnDisk(
            dbChapter.name,
            dbChapter.scanlator,
            dbChapter.url,
            manga.title,
            source,
        )
        return when {
            isDownloaded -> DownloadPageLoader(
                chapter,
                manga,
                source,
                downloadManager,
                downloadProvider,
            )
            source is LocalSource -> source.getFormat(chapter.chapter.toSChapter()).let { format ->
                when (format) {
                    is Format.Directory -> DirectoryPageLoader(
                        context = context,
                        file = format.file,
                        canDeletePages = true,
                        skipCover = chapter.chapter.url.endsWith("/${LocalMangaUrl.LOOSE_PAGES}"),
                        arranger = getArranger(chapter.chapter.url),
                    )
                    is Format.Archive -> ArchivePageLoader(
                        reader = format.file.archiveReader(context),
                        videoDirectory = context.videoCacheDir,
                        arranger = getArranger(chapter.chapter.url),
                        canDeletePages = ChapterEditor.canEdit(chapter.chapter.url),
                    )
                    is Format.Epub -> EpubPageLoader(format.file.epubReader(context))
                    is Format.Video -> VideoPageLoader(format.file)
                }
            }
            source is HttpSource -> HttpPageLoader(chapter, source, chapterCache, appScope, canLoadAhead)
            source is StubSource -> {
                val removedStore = context.appGraph.removedStores.awaitLostSources()[source.id]
                error(
                    if (removedStore != null) {
                        context.stringResource(MR.strings.store_removed_manga, removedStore.name)
                    } else {
                        context.stringResource(MR.strings.source_not_installed, source.toString())
                    },
                )
            }
            else -> error(context.stringResource(MR.strings.loader_not_implemented_error))
        }
    }
}
