package runiyomi.saved

import android.app.RecoverableSecurityException
import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.net.toUri
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.data.saver.Image
import eu.kanade.tachiyomi.data.saver.ImageSaver
import eu.kanade.tachiyomi.data.saver.Location
import eu.kanade.tachiyomi.util.storage.DiskUtil
import okio.Buffer
import okio.BufferedSource
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.decoder.ImageDecoder
import tachiyomi.i18n.MR
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** The images the user saved. Everything here can take a while, so never call it on the main thread. */
@Inject
@SingleIn(AppScope::class)
class SavedPages(
    private val context: Context,
    private val imageSaver: ImageSaver,
) {

    private val files: SavedPagesFiles by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaLibraryFiles(context, context.stringResource(MR.strings.app_name))
        } else {
            PictureFolderFiles(Location.Pictures.create().directory(context), context) {
                DiskUtil.scanMedia(context, it.toUri())
            }
        }
    }

    fun list(): List<SavedPage> = files.list()

    fun read(page: SavedPage): BufferedSource = files.read(page).use { Buffer().readFrom(it) }

    fun delete(page: SavedPage) = files.delete(page)

    fun rename(page: SavedPage, title: String) {
        val suffix = page.extension.let { if (it.isEmpty()) "" else ".$it" }
        // Not in the title's place if the name is too long, so the extension is never cut off
        val valid = DiskUtil.buildValidFilename(title.trim(), DiskUtil.MAX_FILE_NAME_BYTES - suffix.length)
        val name = valid + suffix
        if (name == page.name) return
        val isTaken = list().any {
            it.uri != page.uri && it.folder.equals(page.folder, true) && it.name.equals(name, true)
        }
        if (isTaken) throw NameTakenException()
        files.rename(page, name)
    }

    fun shareUri(page: SavedPage): Uri = files.shareUri(page)

    /** Reads what the editor needs, with a preview no longer than [maxPreviewSize] pixels on a side. */
    fun openForEditing(page: SavedPage, maxPreviewSize: Int = 2048): EditablePage {
        val source = read(page)
        if (ImageUtil.isAnimatedAndSupported(source)) throw AnimatedPageException()
        val type = ImageUtil.findImageType(source.peek().inputStream())
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeStream(source.peek().inputStream(), null, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while (longest / sampleSize > maxPreviewSize) sampleSize *= 2
        return EditablePage(
            preview = decode(source, sampleSize),
            canReplace = type in replaceableTypes,
        )
    }

    /** Replaces the image with the edited one. If writing it fails, the original is put back. */
    fun replace(page: SavedPage, edit: PageEdit) = withEdited(page, edit, keepType = true) { edited ->
        val original = File.createTempFile("saved-original", null, context.cacheDir)
        try {
            files.read(page).use { input -> original.outputStream().use { input.copyTo(it) } }
            replaceSafely(edited, original) { files.overwrite(page) }
        } finally {
            original.delete()
        }
    }

    /** Saves the edited image next to the original. */
    fun saveCopy(page: SavedPage, edit: PageEdit) = withEdited(page, edit, keepType = false) { edited ->
        val taken = list().filter { it.folder.equals(page.folder, true) }.map { it.title }
        // Leaves room for the number and the extension
        val title = DiskUtil.truncateToLength(page.title, DiskUtil.MAX_FILE_NAME_BYTES - 16)
        imageSaver.save(
            Image.Page(
                inputStream = { edited.inputStream() },
                name = freeTitle(title, taken),
                location = Location.Pictures.create(page.folder),
            ),
        )
    }

    /** Saves an image again that was deleted, under another name if there's one with that [name] by now. */
    fun restore(name: String, folder: String, open: () -> InputStream) {
        val taken = list().filter { it.folder.equals(folder, true) }.map { it.title }
        imageSaver.save(
            Image.Page(
                inputStream = open,
                name = freeTitle(name.substringBeforeLast('.', missingDelimiterValue = name), taken),
                location = Location.Pictures.create(folder),
            ),
        )
    }

    /**
     * What to show the user so that Android lets the app change [pages], which were saved before
     * the app was reinstalled. Null if there's no way to ask.
     */
    fun requestAccess(pages: List<SavedPage>, toDelete: Boolean, cause: SecurityException): IntentSender? {
        return try {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                    val uris = pages.map { it.uri.toUri() }
                    if (toDelete) {
                        MediaStore.createDeleteRequest(context.contentResolver, uris)
                    } else {
                        MediaStore.createWriteRequest(context.contentResolver, uris)
                    }.intentSender
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                    (cause as? RecoverableSecurityException)?.userAction?.actionIntent?.intentSender
                else -> null
            }
        } catch (_: IllegalArgumentException) {
            // Only possible for images, not for the formats saved with the documents
            null
        }
    }

    private fun withEdited(page: SavedPage, edit: PageEdit, keepType: Boolean, use: (File) -> Unit) {
        val source = read(page)
        val type = ImageUtil.findImageType(source.peek().inputStream())
        val bitmap = decode(source, sampleSize = 1)
        val area = edit.toPixels(bitmap.width, bitmap.height)
        val matrix = Matrix().apply { postRotate(edit.quarterTurns * 90f) }
        val edited = Bitmap.createBitmap(bitmap, area.x, area.y, area.width, area.height, matrix, false)

        val file = File.createTempFile("saved-edited", null, context.cacheDir)
        try {
            val format = when (type) {
                ImageUtil.ImageType.JPEG -> Bitmap.CompressFormat.JPEG
                ImageUtil.ImageType.WEBP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                else -> {
                    if (keepType && type != ImageUtil.ImageType.PNG) throw IOException("Can't write this format")
                    Bitmap.CompressFormat.PNG
                }
            }
            val isWritten = file.outputStream().use { edited.compress(format, 95, it) }
            if (!isWritten) throw IOException("Can't write the edited image")
            use(file)
        } finally {
            file.delete()
        }
    }

    private fun decode(source: BufferedSource, sampleSize: Int): Bitmap {
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return BitmapFactory.decodeStream(source.peek().inputStream(), null, options)
            // For the formats this version of Android can't read
            ?: ImageDecoder.newInstance(source.peek().inputStream())?.let { decoder ->
                decoder.decode(sampleSize = sampleSize).also { decoder.recycle() }
            }
            ?: throw IOException("Can't read this image")
    }

    companion object {
        private val replaceableTypes = setOf(
            ImageUtil.ImageType.JPEG,
            ImageUtil.ImageType.PNG,
            ImageUtil.ImageType.WEBP,
        )
    }
}

/** @param canReplace false for the formats Android can't write, which can only be saved as a copy. */
class EditablePage(val preview: Bitmap, val canReplace: Boolean)

class NameTakenException : IOException()

class AnimatedPageException : IOException()

/** Writes [edited] to [target]. If that fails halfway, writes [original] back before throwing. */
internal fun replaceSafely(edited: File, original: File, target: () -> OutputStream) {
    fun write(file: File) = target().use { output -> file.inputStream().use { input: InputStream -> input.copyTo(output) } }
    try {
        write(edited)
    } catch (e: IOException) {
        try {
            write(original)
        } catch (restoring: IOException) {
            e.addSuppressed(restoring)
        }
        throw e
    }
}
