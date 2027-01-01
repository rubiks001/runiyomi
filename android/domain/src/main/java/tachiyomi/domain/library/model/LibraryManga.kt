package tachiyomi.domain.library.model

import tachiyomi.domain.manga.model.Manga
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

data class LibraryManga(
    val manga: Manga,
    val categories: List<Long>,
    val totalChapters: Long,
    val readCount: Long,
    val bookmarkCount: Long,
    val latestUpload: Instant?,
    val chapterFetchedAt: Instant?,
    val lastRead: Instant?,
) {
    val id: Long = manga.id

    val unreadCount
        get() = totalChapters - readCount

    val hasBookmarks
        get() = bookmarkCount > 0

    val hasStarted = readCount > 0

    /** Whether it got chapters after it was last read, or after it was added if it wasn't read yet. */
    val hasNewChapters: Boolean
        get() {
            val fetchedAt = chapterFetchedAt ?: return false
            // The first ones come along with the manga
            val since = lastRead ?: manga.favoriteAt?.plus(1.hours) ?: return false
            return unreadCount > 0 && fetchedAt > since
        }
}
