package eu.kanade.tachiyomi.ui.library

import tachiyomi.domain.library.model.LibraryManga

data class LibraryItem(
    val libraryManga: LibraryManga,
    /** All manga that are shown as this one, usually only itself. */
    val members: List<LibraryManga>,
    val downloadCount: Int,
    val unreadCount: Long,
    val isLocal: Boolean,
    val sourceName: String,
    val sourceLanguage: String,
    val hasEpisodes: Boolean,
    val badges: Badges,
) {
    val id: Long = libraryManga.id

    data class Badges(
        val downloadCount: Int,
        val unreadCount: Long,
        val isLocal: Boolean,
        val sourceLanguage: String,
        val isCombined: Boolean,
        /** Whether the user wants to see how much is unread. */
        val showsUnread: Boolean,
    )
}
