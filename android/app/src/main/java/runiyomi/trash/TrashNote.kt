package runiyomi.trash

import kotlinx.serialization.Serializable
import runiyomi.pages.PageJoin

/** Kept next to deleted files, so they can still be restored after the app was reinstalled. */
@Serializable
data class TrashNote(
    val deletedAt: Long,
    val items: List<TrashedItem>,
)

/** Something the user deleted, which can be restored by itself. */
@Serializable
data class TrashedItem(
    val kind: Kind,
    val title: String,
    /** The manga it was in. Empty for a manga, and for pictures that were in no folder. */
    val mangaTitle: String = "",
    /** The files it consists of, as they're called in the trash. */
    val names: List<String>,
    /** Where it goes back: the url of the manga or chapter, or of the chapter a page was in. */
    val url: String = "",
    val manga: SavedManga? = null,
    val chapters: List<SavedChapter> = emptyList(),
    /** Where a page was inside of an archive. */
    val path: String? = null,
) {
    enum class Kind { MANGA, CHAPTER, PAGE, PICTURE }

    /** Such as CBZ, to tell a chapter from the same one before it was converted. */
    val fileType get() = url.substringAfterLast('.', "").uppercase()
        .takeIf { kind == Kind.CHAPTER && it in setOf("CBZ", "ZIP", "CBR", "RAR", "CB7", "7Z", "CBT", "TAR", "EPUB") }
}

/** What the library knew about a deleted manga. Times are in milliseconds. */
@Serializable
data class SavedManga(
    val favoriteAt: Long? = null,
    val categories: List<Long> = emptyList(),
    val viewerFlags: Long = 0,
    val chapterFlags: Long = 0,
    val notes: String = "",
)

/** The reading progress of a deleted chapter. Times are in milliseconds. */
@Serializable
data class SavedChapter(
    val url: String,
    val read: Boolean = false,
    val bookmark: Boolean = false,
    val lastPageRead: Int = 0,
    val fetchedAt: Long = 0,
    val readAt: Long? = null,
    val readDuration: Long = 0,
    /** The order the user gave its pages, if any. */
    val pageOrder: List<String>? = null,
    /** The pages the user joined. */
    val pageJoins: List<PageJoin> = emptyList(),
)
