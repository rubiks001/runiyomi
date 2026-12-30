package eu.kanade.tachiyomi.ui.reader.model

import eu.kanade.tachiyomi.source.model.Page
import runiyomi.video.PageVideo
import java.io.InputStream

open class ReaderPage(
    index: Int,
    url: String = "",
    imageUrl: String? = null,
    var stream: (() -> InputStream)? = null,
) : Page(index, url, imageUrl, null) {

    /** The name, date and size of the page's file in a local chapter. */
    var fileName: String? = null
    var fileDate = 0L
    var fileSize = 0L

    /** Deletes the page's real file. Only set for pages of local chapters kept in a folder. */
    var deleteFile: (() -> Boolean)? = null

    /** Set for pages that show a video instead of an image. */
    var video: PageVideo? = null

    open lateinit var chapter: ReaderChapter
}
