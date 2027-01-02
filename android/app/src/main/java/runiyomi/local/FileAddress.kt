package runiyomi.local

import java.io.File
import java.net.URLDecoder

/**
 * The file at a path or an address that begins with file://. Android writes a space and other letters in such an address
 * as %20 and so on, which a path doesn't have.
 */
internal fun fileAt(address: String): File {
    val path = address.substringAfter("file://")
    val file = File(path)
    if ('%' !in path || path == address || file.exists()) return file
    return try {
        // This one is for forms, where a plus is a space
        File(URLDecoder.decode(path.replace("+", "%2B"), "UTF-8"))
    } catch (_: IllegalArgumentException) {
        file
    }
}
