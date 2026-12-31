package tachiyomi.source.local.io

import java.security.MessageDigest

/**
 * Urls of local manga and chapters. A manga in the main folder is known by its name alone, as in
 * Mihon. One in an added folder also carries that folder's id, so equal names don't get mixed up:
 *
 *     Naruto
 *     folder-1a2b3c4d5e6f:Naruto
 *     folder-1a2b3c4d5e6f:Naruto/Chapter 1.cbz
 *     folder-1a2b3c4d5e6f:*
 *
 * The last one is what lies directly in the added folder. It is listed like a manga, but its folder is the
 * user's, such as Downloads, so that is never deleted, renamed or written to.
 *
 * Deleting and renaming rely on this never resolving to anything outside the manga.
 */
object LocalMangaUrl {

    /** Stands for the images directly in a manga's folder. Not allowed in the name of a real file on Android. */
    const val LOOSE_PAGES = "*"

    /** In place of a manga's name: the videos and archives directly in one of the folders. */
    const val LOOSE_FILES = "*"

    private val AddedFolderUrl = Regex("folder-([0-9a-f]{12}):(.*)", RegexOption.DOT_MATCHES_ALL)

    /** Depends on the address only, so adding a folder again brings its manga back. */
    fun folderId(folderUri: String): String {
        return MessageDigest.getInstance("SHA-256")
            .digest(folderUri.toByteArray())
            .take(6)
            .joinToString("") { "%02x".format(it) }
    }

    fun create(folderId: String?, name: String): String {
        return if (folderId == null) name else "folder-$folderId:$name"
    }

    /** @return the id of the added folder, or null for the main one, and the name of the manga's folder. */
    fun parse(mangaUrl: String): Pair<String?, String>? {
        val match = AddedFolderUrl.matchEntire(mangaUrl)
        val name = match?.groupValues?.get(2) ?: mangaUrl
        return if (isPlainFileName(name)) match?.groupValues?.get(1) to name else null
    }

    fun isLooseFiles(mangaUrl: String): Boolean = parse(mangaUrl)?.second == LOOSE_FILES

    fun splitChapter(chapterUrl: String): Pair<String, String>? {
        val mangaUrl = chapterUrl.substringBefore('/')
        val chapterName = chapterUrl.substringAfter('/', "")
        return if (parse(mangaUrl) != null && isPlainFileName(chapterName)) mangaUrl to chapterName else null
    }

    /** Whether [name] can only refer to something directly inside a folder. */
    fun isPlainFileName(name: String): Boolean {
        return name.isNotBlank() && name != "." && name != ".." && name.none { it in "/\\\u0000" }
    }
}
