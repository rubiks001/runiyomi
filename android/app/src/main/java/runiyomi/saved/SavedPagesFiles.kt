package runiyomi.saved

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.contentValuesOf
import androidx.core.net.toUri
import eu.kanade.tachiyomi.util.storage.getUriCompat
import tachiyomi.core.common.util.system.ImageUtil
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** Reads and changes the saved images where Android keeps them. */
interface SavedPagesFiles {

    fun list(): List<SavedPage>

    fun read(page: SavedPage): InputStream

    /** Empties the image and returns where to write the new one. */
    fun overwrite(page: SavedPage): OutputStream

    /** Deletes the real image. Does nothing if it's already gone. */
    fun delete(page: SavedPage)

    /** @param name with the extension. */
    fun rename(page: SavedPage, name: String)

    fun shareUri(page: SavedPage): Uri
}

private val imageExtensions = ImageUtil.ImageType.entries.map { it.extension } + "jpeg"

private fun String.isImageName() = substringAfterLast('.', "").lowercase() in imageExtensions

/**
 * From Android 10 the images are in the media library. An app can always change the ones it saved itself.
 * Any other one throws a [SecurityException] until the user allows it.
 */
@RequiresApi(Build.VERSION_CODES.Q)
class MediaLibraryFiles(private val context: Context, private val appName: String) : SavedPagesFiles {

    private val resolver get() = context.contentResolver

    // The formats Android doesn't know are saved with the documents instead
    override fun list(): List<SavedPage> =
        list(
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            "${Environment.DIRECTORY_PICTURES}/$appName/",
        ) + list(
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            "${Environment.DIRECTORY_DOCUMENTS}/$appName/",
        )

    private fun list(collection: Uri, root: String): List<SavedPage> {
        val pages = mutableListOf<SavedPage>()
        resolver.query(
            collection,
            arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.RELATIVE_PATH,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_MODIFIED,
            ),
            "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
            arrayOf("$root%"),
            null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(1) ?: continue
                val path = cursor.getString(2) ?: continue
                if (!path.startsWith(root, ignoreCase = true) || !name.isImageName()) continue
                pages += SavedPage(
                    uri = ContentUris.withAppendedId(collection, cursor.getLong(0)).toString(),
                    name = name,
                    folder = path.drop(root.length).trim('/'),
                    size = cursor.getLong(3),
                    modifiedAt = cursor.getLong(4),
                )
            }
        }
        return pages
    }

    override fun read(page: SavedPage): InputStream =
        resolver.openInputStream(page.uri.toUri()) ?: throw IOException("Can't read ${page.name}")

    // Without the "t" a smaller image would keep the end of the old one
    override fun overwrite(page: SavedPage): OutputStream =
        resolver.openOutputStream(page.uri.toUri(), "wt") ?: throw IOException("Can't write ${page.name}")

    override fun delete(page: SavedPage) {
        resolver.delete(page.uri.toUri(), null, null)
    }

    override fun rename(page: SavedPage, name: String) {
        val changed = resolver.update(
            page.uri.toUri(),
            contentValuesOf(MediaStore.MediaColumns.DISPLAY_NAME to name),
            null,
            null,
        )
        if (changed == 0) throw IOException("Can't rename ${page.name}")
    }

    override fun shareUri(page: SavedPage): Uri = page.uri.toUri()
}

/** Before Android 10 the images are normal files. [onChanged] tells gallery apps that one changed. */
class PictureFolderFiles(
    private val root: File,
    private val context: Context,
    private val onChanged: (File) -> Unit,
) : SavedPagesFiles {

    override fun list(): List<SavedPage> = root.walkTopDown()
        .filter { it.isFile && it.name.isImageName() }
        .map {
            SavedPage(
                uri = it.toURI().toString(),
                name = it.name,
                folder = it.parentFile!!.relativeTo(root).path,
                size = it.length(),
                modifiedAt = it.lastModified() / 1000,
            )
        }
        .toList()

    override fun read(page: SavedPage): InputStream = page.file.inputStream()

    override fun overwrite(page: SavedPage): OutputStream = page.file.outputStream()

    override fun delete(page: SavedPage) {
        val file = page.file
        if (!file.delete() && file.exists()) throw IOException("Can't delete ${page.name}")
        onChanged(file)
        // Never deletes a folder that still has something in it
        file.parentFile?.takeIf { it != root }?.delete()
    }

    override fun rename(page: SavedPage, name: String) {
        val file = page.file
        val target = file.resolveSibling(name)
        // Android's shared storage ignores case, so the target can be the same file
        if (target.exists() && !name.equals(page.name, ignoreCase = true)) throw IOException("$name exists")
        if (!file.renameTo(target)) throw IOException("Can't rename ${page.name}")
        onChanged(file)
        onChanged(target)
    }

    override fun shareUri(page: SavedPage): Uri = page.file.getUriCompat(context)

    private val SavedPage.file: File get() {
        val file = File(java.net.URI(uri))
        // The uri comes from list(), but nothing outside the app's picture folder may ever be changed
        require(file.normalize().startsWith(root.normalize())) { "Not a saved page" }
        return file
    }
}
