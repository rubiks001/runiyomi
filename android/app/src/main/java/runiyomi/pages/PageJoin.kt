package runiyomi.pages

import dev.icerock.moko.resources.StringResource
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import kotlinx.serialization.Serializable
import tachiyomi.i18n.MR
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.lang.ref.SoftReference

enum class JoinLayout(val label: StringResource) {
    /** The first page on top. */
    STACKED(MR.strings.join_pages_stacked),
    LEFT_FIRST(MR.strings.join_pages_left_first),
    RIGHT_FIRST(MR.strings.join_pages_right_first),
}

/** Pages of a local chapter that the user wants to see as one. */
@Serializable
data class PageJoin(val names: List<String>, val layout: JoinLayout)

/** Pages that are shown as one, or a page by itself if there's no [layout]. */
data class PageGroup<T>(val pages: List<T>, val layout: JoinLayout?)

/** A joined page goes where the first of its pages was. Pages that are gone by now are left out. */
fun <T : Any> groupJoined(pages: List<T>, joins: List<PageJoin>, name: (T) -> String?): List<PageGroup<T>> {
    val byName = pages.associateBy(name)
    val groups = mutableMapOf<T, PageGroup<T>>()
    joins.forEach { join ->
        val parts = join.names.distinct().mapNotNull(byName::get).filter { it !in groups }
        if (parts.size > 1) PageGroup(parts, join.layout).let { group -> parts.forEach { groups[it] = group } }
    }
    val added = mutableSetOf<T>()
    return pages.mapNotNull { page ->
        val group = groups[page] ?: return@mapNotNull PageGroup(listOf(page), null)
        // Pages in one group come up once each, but the group itself only the first time
        group.takeIf { added.add(it.pages.first()) }
    }
}

/** Shows pages the user joined as one, and tells which ones could be. */
fun joinPages(pages: List<ReaderPage>, joins: List<PageJoin>): List<ReaderPage> {
    // Joining would leave only the first frame of a moving image
    pages.forEach { it.canJoin = it.video == null && it.fileName?.endsWith(".gif", ignoreCase = true) == false }
    if (joins.isEmpty()) return pages
    return groupJoined(pages, joins) { page -> page.fileName.takeIf { page.canJoin } }.mapIndexed { index, group ->
        if (group.layout == null) group.pages.single().withIndex(index) else joinedPage(group.pages, group.layout, index)
    }
}

/** One page made of [parts]. Their files stay as they are, the image is put together when it's shown. */
fun joinedPage(parts: List<ReaderPage>, layout: JoinLayout, index: Int = 0) = ReaderPage(index).apply {
    fileName = parts.first().fileName
    fileDate = parts.first().fileDate
    fileSize = parts.sumOf { it.fileSize }
    canJoin = true
    joined = JoinedParts(parts, layout)
    stream = joined!!::open
    status = parts.first().status
}

private fun ReaderPage.withIndex(newIndex: Int): ReaderPage {
    if (newIndex == index) return this
    val page = this
    return ReaderPage(newIndex, url, imageUrl, stream).apply {
        fileName = page.fileName
        fileDate = page.fileDate
        fileSize = page.fileSize
        canDelete = page.canDelete
        canJoin = page.canJoin
        joined = page.joined
        video = page.video
        status = page.status
    }
}

class JoinedParts(val pages: List<ReaderPage>, val layout: JoinLayout) {

    // The long strip reads a page again each time it comes back into view
    private var image = SoftReference<ByteArray>(null)

    @Synchronized
    fun open(): InputStream {
        val bytes = image.get()
            ?: PageJoiner.join(pages.map { it.stream!! }, layout).image.readByteArray().also { image = SoftReference(it) }
        return ByteArrayInputStream(bytes)
    }
}

/** The names of the files this page shows. */
val ReaderPage.fileNames: List<String>
    get() = joined?.pages?.mapNotNull { it.fileName } ?: listOfNotNull(fileName)
