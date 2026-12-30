package eu.kanade.tachiyomi.ui.reader.model

import eu.kanade.tachiyomi.source.model.Page
import java.io.InputStream

open class ReaderPage(
    index: Int,
    url: String = "",
    imageUrl: String? = null,
    var stream: (() -> InputStream)? = null,
) : Page(index, url, imageUrl, null) {

    /** Deletes the page's real file. Only set for pages of local chapters kept in a folder. */
    var deleteFile: (() -> Boolean)? = null

    open lateinit var chapter: ReaderChapter
}
