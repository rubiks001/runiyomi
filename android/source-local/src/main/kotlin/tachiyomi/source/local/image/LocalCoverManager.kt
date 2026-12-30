package tachiyomi.source.local.image

import android.content.Context
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.util.storage.DiskUtil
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
        return find(fileSystem.getFilesInMangaDirectory(mangaUrl))
    }

    /** Like [find], but answers from memory if the folder didn't change since the last time. */
    fun findAddress(folder: LocalMangaFolder): String? {
        return index.get(folder.directory.uri.toString(), folder.directory.lastModified) {
            folder.directory.file?.let { find(fileSystem.list(it)) }?.uri?.toString()
        }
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

    fun update(
        manga: SManga,
        inputStream: InputStream,
    ): UniFile? {
        val directory = fileSystem.getMangaDirectory(manga.url)
        if (directory == null) {
            inputStream.close()
            return null
        }

        val targetFile = find(manga.url) ?: directory.createFile(DEFAULT_COVER_NAME)!!

        inputStream.use { input ->
            targetFile.openOutputStream().use { output ->
                input.copyTo(output)
            }
        }

        DiskUtil.createNoMediaFile(directory, context)

        manga.thumbnail_url = targetFile.uri.toString()
        return targetFile
    }
}
