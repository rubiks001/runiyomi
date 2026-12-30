package tachiyomi.source.local.io

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.domain.storage.service.StoragePreferences

/** A manga's own folder. [url] is what the library knows it by. */
class LocalMangaFolder(val url: String, val directory: LocalFile)

@Inject
@SingleIn(AppScope::class)
class LocalSourceFileSystem(
    private val context: Context,
    private val storageManager: StorageManager,
    private val storagePreferences: StoragePreferences,
) {

    /** The "local" folder in the storage location. */
    private fun getMainDirectory(): UniFile? {
        return storageManager.getLocalSourceDirectory()
    }

    private fun getAddedDirectories(): Map<String, UniFile> {
        return storagePreferences.localFolders.get()
            .mapNotNull { uri ->
                val directory = UniFile.fromUri(context, uri.toUri())?.takeIf { it.isDirectory }
                directory?.let { LocalMangaUrl.folderId(uri) to it }
            }
            .toMap()
    }

    /** The folders that hold manga, by the id in the urls of those. A folder that can't be reached is left out. */
    fun getRoots(): Map<String?, UniFile> {
        val main = getMainDirectory()
        val added = getAddedDirectories().filterValues { it.filePath == null || it.filePath != main?.filePath }
        return buildMap {
            if (main != null) put(null, main)
            putAll(added)
        }
    }

    /** The manga in every folder. */
    fun getMangaFolders(): List<LocalMangaFolder> {
        return getRoots().flatMap { (id, directory) -> directory.childDirectories(id) }
    }

    private fun UniFile.childDirectories(folderId: String?): List<LocalMangaFolder> {
        return listLocalFiles(context)
            .filter { it.isDirectory && !it.isHidden && LocalMangaUrl.isPlainFileName(it.name) }
            .distinctBy { it.name }
            .map { LocalMangaFolder(LocalMangaUrl.create(folderId, it.name), it) }
    }

    /** The ids and names of all folders, the main one first with null as its id. Doesn't check if they're there. */
    fun getFolderNames(mainName: String): List<Pair<String?, String>> {
        return listOf(null to mainName) + storagePreferences.localFolders.get().map { uri ->
            val path = Uri.decode(uri.substringAfterLast('/'))
            LocalMangaUrl.folderId(uri) to path.substringAfterLast('/').substringAfterLast(':').ifEmpty { path }
        }.sortedBy { it.second.lowercase() }
    }

    fun getMangaDirectory(mangaUrl: String): UniFile? {
        val (folderId, name) = LocalMangaUrl.parse(mangaUrl) ?: return null
        val parent = if (folderId == null) getMainDirectory() else getAddedDirectories()[folderId]
        return parent
            ?.findFile(name)
            ?.takeIf { it.isDirectory }
    }

    fun getFilesInMangaDirectory(mangaUrl: String): List<LocalFile> {
        return getMangaDirectory(mangaUrl)?.let(::list).orEmpty()
    }

    fun list(directory: UniFile): List<LocalFile> = directory.listLocalFiles(context)

    fun getChapterFile(chapterUrl: String): UniFile? {
        val (mangaUrl, chapterName) = LocalMangaUrl.splitChapter(chapterUrl) ?: return null
        val directory = getMangaDirectory(mangaUrl) ?: return null
        return if (chapterName == LocalMangaUrl.LOOSE_PAGES) directory else directory.findFile(chapterName)
    }
}
