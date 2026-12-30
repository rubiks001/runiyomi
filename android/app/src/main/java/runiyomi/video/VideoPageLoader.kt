package runiyomi.video

import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.loader.PageLoader
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage

/** Loads a chapter that is a single video, such as an episode. */
internal class VideoPageLoader(private val file: UniFile) : PageLoader() {

    override var isLocal: Boolean = true

    override suspend fun getPages(): List<ReaderPage> = listOf(
        ReaderPage(0).apply {
            stream = { file.openInputStream() }
            video = PageVideo { file.uri }
            status = Page.State.Ready
        },
    )
}
