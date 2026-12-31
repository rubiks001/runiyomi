package tachiyomi.source.local.image

import android.content.Context
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.util.storage.DiskUtil
import tachiyomi.core.common.storage.openEmptiedOutputStream
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.source.local.io.LocalFile
import tachiyomi.source.local.io.LocalFolderIndex
import tachiyomi.source.local.io.LocalMangaFolder
import tachiyomi.source.local.io.LocalSourceFileSystem
import java.io.File
import java.io.InputStream

private const val DEFAULT_COVER_NAME = "cover.jpg"

@Inject
@SingleIn(AppScope::class)
class LocalCoverManager(
    private val context: Context,
    private val fileSystem: LocalSourceFileSystem,
) {

    private val index by lazy { LocalFolderIndex(File(context.filesDir, "local-covers.jsonl")) }

    fun find(mangaUrl: String): UniFile? {
        return find(fileSystem.getFilesInMangaDirectory(mangaUrl)) ?: findOwn(mangaUrl)
    }

    /** The cover the app keeps to itself, see [LocalSourceFileSystem.getOwnDirectory]. */
    private fun findOwn(mangaUrl: String): UniFile? {
        val file = fileSystem.getOwnDirectory(mangaUrl)?.resolve(DEFAULT_COVER_NAME)
        return file?.takeIf { it.length() > 0 }?.let(UniFile::fromFile)
    }

    /** Like [find], but answers from memory if the folder didn't change since the last time. */
    fun findAddress(folder: LocalMangaFolder): String? {
        // What is called cover.jpg in a folder such as Downloads can be anything
        if (folder.isLooseFiles) return findOwn(folder.url)?.uri?.toString()
        return index.get(folder.directory.uri.toString(), folder.directory.lastModified) {
            folder.directory.file?.let { find(fileSystem.list(it)) }?.uri?.toString()
        } ?: findOwn(folder.url)?.uri?.toString()
    }

    private fun find(files: List<LocalFile>): UniFile? {
        return files
            // Get all file whose names start with "cover"
            .filter { !it.isDirectory && it.nameWithoutExtension.equals("cover", ignoreCase = true) }
            // Get the first actual image
            .firstNotNullOfOrNull { cover ->
                cover.file?.takeIf { file -> ImageUtil.isImage(cover.name) { file.openInputStream() } }
            }
    }

    /** Saves a cover that was taken from a chapter, unless the folder has one, which may be the user's own. */
    fun add(manga: SManga, inputStream: InputStream): UniFile? = inputStream.use { input ->
        if (find(manga.url) != null) return null
        val own = fileSystem.getOwnDirectory(manga.url)
        if (own != null) return writeOwn(manga, own, input)
        val directory = fileSystem.getMangaDirectory(manga.url) ?: return null
        // Gives the existing file if there's one after all
        val file = directory.createFile(DEFAULT_COVER_NAME)?.takeIf { it.length() == 0L } ?: return null
        try {
            write(file, input)
        } catch (e: Exception) {
            // Half an image would count as the cover from now on
            file.delete()
            throw e
        }
        use(manga, directory, file)
    }

    /** Replaces the cover with the one the user chose. */
    fun update(
        manga: SManga,
        inputStream: InputStream,
    ): UniFile? {
        val directory = fileSystem.getMangaDirectory(manga.url)
        if (directory == null) {
            inputStream.close()
            return null
        }

        val existing = find(fileSystem.getFilesInMangaDirectory(manga.url))
        val own = fileSystem.getOwnDirectory(manga.url)
        if (existing == null && own != null) return inputStream.use { writeOwn(manga, own, it) }
        val targetFile = existing ?: directory.createFile(DEFAULT_COVER_NAME)!!

        inputStream.use { write(targetFile, it) }
        if (own != null) {
            manga.thumbnail_url = targetFile.uri.toString()
            return targetFile
        }
        return use(manga, directory, targetFile)
    }

    private fun writeOwn(manga: SManga, folder: File, input: InputStream): UniFile? {
        folder.mkdirs()
        // Only a whole image takes the place of the last one
        val new = folder.resolve("$DEFAULT_COVER_NAME.new")
        new.outputStream().use { input.copyTo(it) }
        val file = folder.resolve(DEFAULT_COVER_NAME)
        if (!new.renameTo(file)) return null
        return UniFile.fromFile(file)?.also { manga.thumbnail_url = it.uri.toString() }
    }

    private fun write(file: UniFile, input: InputStream) {
        file.openEmptiedOutputStream().use { input.copyTo(it) }
    }

    private fun use(manga: SManga, directory: UniFile, file: UniFile): UniFile {
        manga.thumbnail_url = file.uri.toString()
        DiskUtil.createNoMediaFile(directory, context)
        return file
    }
}
