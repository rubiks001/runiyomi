package tachiyomi.source.local.io

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.hippo.unifile.UniFile
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.io.IOException

/**
 * Something in a folder, with everything Android tells about it when listing the folder. Asking a [UniFile] for
 * its type or date is a request to another app each time, which adds up to seconds in large folders.
 */
class LocalFile(
    val name: String,
    val uri: Uri,
    val isDirectory: Boolean,
    val lastModified: Long,
    val size: Long,
    open: () -> UniFile?,
) {
    /** Null if it can't be reached any more. */
    val file: UniFile? by lazy(open)

    val extension: String get() = name.substringAfterLast('.', "")

    val nameWithoutExtension: String get() = name.substringBeforeLast('.')

    val isHidden: Boolean get() = name.startsWith('.')
}

/** Lists the folder with a single request where possible. */
fun UniFile.listLocalFiles(context: Context): List<LocalFile> {
    val folder: Uri? = uri
    if (folder?.scheme == ContentResolver.SCHEME_CONTENT) {
        try {
            return listDocuments(context, folder)
        } catch (e: Exception) {
            // Some storage apps don't support this, the slower way below may still work
            logcat(LogPriority.WARN, e) { "Listing one by one" }
        }
    }
    return listFiles().orEmpty().mapNotNull { file ->
        val name = file.name ?: return@mapNotNull null
        LocalFile(name, file.uri, file.isDirectory, file.lastModified(), file.length()) { file }
    }
}

private fun listDocuments(context: Context, folder: Uri): List<LocalFile> {
    val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, DocumentsContract.getDocumentId(folder))
    val columns = arrayOf(
        Document.COLUMN_DOCUMENT_ID,
        Document.COLUMN_DISPLAY_NAME,
        Document.COLUMN_MIME_TYPE,
        Document.COLUMN_LAST_MODIFIED,
        Document.COLUMN_SIZE,
    )
    val cursor = context.contentResolver.query(children, columns, null, null, null)
        ?: error("No answer from the storage")
    return cursor.use {
        buildList(it.count) {
            while (it.moveToNext()) {
                val id = it.getString(0) ?: continue
                val name = it.getString(1) ?: continue
                val uri = DocumentsContract.buildDocumentUriUsingTree(folder, id)
                add(
                    LocalFile(
                        name = name,
                        uri = uri,
                        isDirectory = it.getString(2) == Document.MIME_TYPE_DIR,
                        lastModified = it.getLong(3),
                        size = it.getLong(4),
                    ) { UniFile.fromUri(context, uri) },
                )
            }
        }
    }
}

/**
 * Moves this into another folder of the same storage. Nothing is copied, so it takes no space and hardly any time.
 *
 * @param name what this is called, which it keeps. There must be nothing with that name in [to].
 */
fun UniFile.moveTo(context: Context, name: String, from: UniFile, to: UniFile) {
    if (uri?.scheme == ContentResolver.SCHEME_CONTENT) {
        DocumentsContract.moveDocument(context.contentResolver, uri, from.uri, to.uri)
            ?: throw IOException("Can't move $name")
    } else {
        val target = File(to.filePath!!, name)
        if (target.exists() || !File(from.filePath!!, name).renameTo(target)) throw IOException("Can't move $name")
    }
}
