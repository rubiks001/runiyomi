package eu.kanade.tachiyomi.ui.reader.loader

import android.content.Context
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import runiyomi.pages.PageArranger
import runiyomi.video.PageVideo
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.core.common.util.system.VideoUtil
import tachiyomi.source.local.io.LocalFile
import tachiyomi.source.local.io.listLocalFiles
import java.io.IOException
import java.io.InputStream

/**
 * Loader used to load a chapter from a directory given on [file].
 */
internal class DirectoryPageLoader(
    private val context: Context,
    val file: UniFile,
    private val canDeletePages: Boolean = false,
    private val skipCover: Boolean = false,
    private val arranger: PageArranger = PageArranger(),
) : PageLoader() {

    override var isLocal: Boolean = true

    override suspend fun getPages(): List<ReaderPage> {
        return file.listLocalFiles(context)
            .filter { !it.isDirectory && !it.isSeparateCover() && it.isPage() }
            .let { files -> arranger.arrange(files) { PageArranger.Info(it.name, it.lastModified, it.size) } }
            .mapIndexed { i, file ->
                ReaderPage(i).apply {
                    fileName = file.name
                    fileDate = file.lastModified
                    fileSize = file.size
                    stream = { file.open() }
                    if (VideoUtil.isVideo(file.name)) video = PageVideo { file.uri }
                    if (canDeletePages) deleteFile = { file.file?.delete() == true }
                    status = Page.State.Ready
                }
            }
    }

    private fun LocalFile.open(): InputStream = (file ?: throw IOException("$name is gone")).openInputStream()

    private fun LocalFile.isPage() = VideoUtil.isVideo(name) || ImageUtil.isImage(name) { open() }

    /** In a manga's own folder, next to its chapters, "cover" is the cover rather than a page. */
    private fun LocalFile.isSeparateCover(): Boolean {
        return skipCover && nameWithoutExtension.equals("cover", ignoreCase = true)
    }
}
