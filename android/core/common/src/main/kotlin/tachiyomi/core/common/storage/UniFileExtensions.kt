package tachiyomi.core.common.storage

import com.hippo.unifile.UniFile
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

val UniFile.extension: String?
    get() = name?.substringAfterLast('.')

val UniFile.nameWithoutExtension: String?
    get() = name?.substringBeforeLast('.')

val UniFile.displayablePath: String
    get() = filePath ?: uri.toString()

/**
 * For writing over what's in the file. With only [UniFile.openOutputStream], the end of a longer old version stays
 * behind the new one in folders chosen with Android's picker.
 */
fun UniFile.openEmptiedOutputStream(): OutputStream {
    val output = openOutputStream()
    try {
        (output as? FileOutputStream)?.channel?.truncate(0)
    } catch (_: IOException) {
        // Not a file on the device, such as one that is sent on to an online storage
    }
    return output
}
