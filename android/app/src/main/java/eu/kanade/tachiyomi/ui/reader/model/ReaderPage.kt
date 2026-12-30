package eu.kanade.tachiyomi.ui.reader.model

import eu.kanade.tachiyomi.source.model.Page
import runiyomi.pages.JoinedParts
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
    var canDelete: Boolean = false

    /** Whether the user can join the page with another one. Only for pages of local chapters. */
    var canJoin: Boolean = false

    /** Set for pages the user made out of several others. */
    var joined: JoinedParts? = null

    /** Whether the image is wide or moves, so it can't be next to another page. Unknown until it was loaded. */
    var isAlone: Boolean = false

    /** Whether the user moved the pairs of pages by one from this page on. */
    var isShifted: Boolean = false

    /** Set for pages that show a video instead of an image. */
    var video: PageVideo? = null

    open lateinit var chapter: ReaderChapter
}
