package tachiyomi.source.local.io

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.VideoUtil
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.domain.storage.service.StoragePreferences
import tachiyomi.i18n.MR
import java.io.File
import java.security.MessageDigest

/** A manga's own folder. [url] is what the library knows it by. */
class LocalMangaFolder(val url: String, val directory: LocalFile, val title: String = directory.name) {
    val isLooseFiles: Boolean get() = LocalMangaUrl.isLooseFiles(url)
}

@Inject
@SingleIn(AppScope::class)
class LocalSourceFileSystem(
    private val context: Context,
    private val storageManager: StorageManager,
    private val storagePreferences: StoragePreferences,
    private val phoneVideos: PhoneVideos,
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

    /** The manga in every folder, without those the user hid unless [withHidden]. */
    fun getMangaFolders(withHidden: Boolean = false): List<LocalMangaFolder> {
        val roots = getRoots()
        val inRoots = roots.flatMap { (id, directory) -> directory.childDirectories(id) }
        val hidden = if (withHidden) emptySet() else storagePreferences.hiddenLocalManga.get()
        return (inRoots + getPhoneFolders(roots.values)).filter { it.url !in hidden }
    }

    private fun UniFile.childDirectories(folderId: String?): List<LocalMangaFolder> {
        val files = listLocalFiles(context)
        val folders = files
            .filter { it.isDirectory && !it.isHidden && LocalMangaUrl.isPlainFileName(it.name) }
            .distinctBy { it.name }
            .map { LocalMangaFolder(LocalMangaUrl.create(folderId, it.name), it) }
        return folders + listOfNotNull(looseFiles(this, folderId, files))
    }

    /** What lies directly in [folder], if there is something to watch or read. */
    private fun looseFiles(
        folder: UniFile,
        folderId: String?,
        files: List<LocalFile>,
        title: String? = null,
    ): LocalMangaFolder? {
        val loose = files.filter(::isLooseFile).ifEmpty { return null }
        val name = folder.name ?: return null
        return LocalMangaFolder(
            url = LocalMangaUrl.create(folderId, LocalMangaUrl.LOOSE_FILES),
            // The date of the folder itself also changes with everything else that is put in it
            directory = LocalFile(name, folder.uri, true, loose.maxOf { it.lastModified }, 0) { folder },
            title = title ?: name,
        )
    }

    /** The folders with videos that Android knows of, unless they're in one of the [roots] already. */
    private fun getPhoneFolders(roots: Collection<UniFile>): List<LocalMangaFolder> {
        if (!storagePreferences.showPhoneVideos.get()) return emptyList()
        val covered = roots.mapNotNull { it.filePath?.trimEnd('/') }
        val paths = phoneVideos.findFolders()
            .filterTo(mutableSetOf()) { path -> covered.none { path == it || path.startsWith("$it/") } }
        storagePreferences.phoneVideoFolders.set(paths)
        return paths
            .mapNotNull { path ->
                val folder = UniFile.fromFile(File(path)) ?: return@mapNotNull null
                looseFiles(folder, phoneFolderId(path), folder.listLocalFiles(context), phoneFolderName(path))
            }
    }

    /** Whether the folder was found on the phone rather than added by the user. */
    fun isPhoneFolder(folderId: String?): Boolean {
        return storagePreferences.showPhoneVideos.get() &&
            storagePreferences.phoneVideoFolders.get().any { phoneFolderId(it) == folderId }
    }

    /** Android calls the phone's own storage "0", or something higher for other people using the phone. */
    private fun phoneFolderName(path: String): String {
        val name = path.trimEnd('/').substringAfterLast('/')
        val isStorage = path.startsWith("/storage/emulated/") && name.all(Char::isDigit) && path.count { it == '/' } == 3
        return if (isStorage) context.stringResource(MR.strings.local_internal_storage) else name
    }

    private fun phoneFolderId(path: String) = LocalMangaUrl.folderId("file://$path")

    private fun getPhoneDirectory(folderId: String): UniFile? {
        if (!storagePreferences.showPhoneVideos.get()) return null
        return storagePreferences.phoneVideoFolders.get()
            .find { phoneFolderId(it) == folderId }
            ?.let { UniFile.fromFile(File(it)) }
    }

    /** The ids and names of all folders, the main one first with null as its id. Doesn't check if they're there. */
    fun getFolderNames(mainName: String): List<Pair<String?, String>> {
        val added = storagePreferences.localFolders.get().map { uri ->
            val path = Uri.decode(uri.substringAfterLast('/'))
            LocalMangaUrl.folderId(uri) to path.substringAfterLast('/').substringAfterLast(':').ifEmpty { path }
        }
        val onPhone = if (storagePreferences.showPhoneVideos.get()) {
            storagePreferences.phoneVideoFolders.get().map { phoneFolderId(it) to phoneFolderName(it) }
        } else {
            emptyList()
        }
        return listOf(null to mainName) + (added + onPhone).sortedBy { it.second.lowercase() }
    }

    fun getMangaDirectory(mangaUrl: String): UniFile? {
        val (folderId, name) = LocalMangaUrl.parse(mangaUrl) ?: return null
        val parent = when (folderId) {
            null -> getMainDirectory()
            else -> getAddedDirectories()[folderId] ?: getPhoneDirectory(folderId)
        }
        if (name == LocalMangaUrl.LOOSE_FILES) return parent
        return parent
            ?.findFile(name)
            ?.takeIf { it.isDirectory }
    }

    /**
     * A place in the app for what belongs to the manga but must not go in its folder: a cover there would show up
     * between the user's own files, and a .nomedia file would hide all of them from the gallery. Null if the manga
     * is in the main folder, which is only there for Runiyomi.
     */
    fun getOwnDirectory(mangaUrl: String): File? {
        val (folderId, name) = LocalMangaUrl.parse(mangaUrl) ?: return null
        if (folderId == null && name != LocalMangaUrl.LOOSE_FILES) return null
        val hash = MessageDigest.getInstance("SHA-256").digest(mangaUrl.toByteArray()).take(12)
        return File(context.noBackupFilesDir, "local-details/" + hash.joinToString("") { "%02x".format(it) })
    }

    fun getFilesInMangaDirectory(mangaUrl: String): List<LocalFile> {
        return getMangaDirectory(mangaUrl)?.let { listManga(mangaUrl, it) }.orEmpty()
    }

    /** Everything in the manga's [directory] that is part of the manga. */
    fun listManga(mangaUrl: String, directory: UniFile): List<LocalFile> = ownFiles(mangaUrl, list(directory))

    fun ownFiles(mangaUrl: String, files: List<LocalFile>): List<LocalFile> {
        return if (LocalMangaUrl.isLooseFiles(mangaUrl)) files.filter(::isLooseFile) else files
    }

    fun list(directory: UniFile): List<LocalFile> = directory.listLocalFiles(context)

    fun getChapterFile(chapterUrl: String): UniFile? {
        val (mangaUrl, chapterName) = LocalMangaUrl.splitChapter(chapterUrl) ?: return null
        val directory = getMangaDirectory(mangaUrl) ?: return null
        return if (chapterName == LocalMangaUrl.LOOSE_PAGES) directory else directory.findFile(chapterName)
    }

    companion object {
        private val comics = setOf("cbz", "cbr", "cb7", "cbt", "epub")

        /**
         * Whether the file counts if it lies next to the manga's folders. A folder such as Downloads has many ZIP
         * files and pictures that have nothing to do with manga, so only what's surely a comic or a video does.
         */
        fun isLooseFile(file: LocalFile): Boolean {
            if (file.isDirectory || file.isHidden || !LocalMangaUrl.isPlainFileName(file.name)) return false
            return VideoUtil.isVideo(file.name) || file.extension.lowercase() in comics
        }
    }
}
