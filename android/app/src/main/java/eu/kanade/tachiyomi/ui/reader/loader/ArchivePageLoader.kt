package eu.kanade.tachiyomi.ui.reader.loader

import androidx.core.net.toUri
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import mihon.core.archive.ArchiveReader
import runiyomi.pages.PageArranger
import runiyomi.video.PageVideo
import runiyomi.video.UnpackedVideos
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.core.common.util.system.VideoUtil
import java.io.File

/**
 * Loader used to load a chapter from an archive file.
 *
 * @param videoDirectory where to unpack videos to while the chapter is open.
 */
internal class ArchivePageLoader(
    private val reader: ArchiveReader,
    videoDirectory: File,
    private val arranger: PageArranger = PageArranger(),
    private val canDeletePages: Boolean = false,
) : PageLoader() {
    override var isLocal: Boolean = true

    private val videos = UnpackedVideos(videoDirectory)

    override suspend fun getPages(): List<ReaderPage> = reader.useEntries { entries ->
        entries
            .filter { it.isFile && isPage(it.name) }
            .toList()
            .let { found -> arranger.arrange(found) { PageArranger.Info(it.name) } }
            .let { pages ->
                pages.mapIndexed { i, entry ->
                    ReaderPage(i).apply {
                        fileName = entry.name
                        stream = { reader.getInputStream(entry.name)!! }
                        if (VideoUtil.isVideo(entry.name)) {
                            video = PageVideo { videos.get(i) { reader.getInputStream(entry.name)!! }.toUri() }
                        }
                        // An archive without any pages would be of no use
                        canDelete = canDeletePages && pages.size > 1
                        status = Page.State.Ready
                    }
                }
            }
    }

    private fun isPage(name: String): Boolean {
        return VideoUtil.isVideo(name) || ImageUtil.isImage(name) { reader.getInputStream(name)!! }
    }

    override suspend fun loadPage(page: ReaderPage) {
        check(!isRecycled)
    }

    override fun recycle() {
        super.recycle()
        reader.close()
        videos.close()
    }
}
