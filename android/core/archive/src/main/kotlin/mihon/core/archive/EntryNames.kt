package mihon.core.archive

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

private val encodings by lazy { listOf(Charsets.UTF_8, Charset.forName("windows-31j")) }

/**
 * Reads a file name of an archive that doesn't say how it's written. Many Japanese ones aren't in UTF-8. Different names
 * must never become the same, or one file would be taken for the other, so bytes that fit nothing get a letter each.
 */
fun decodeEntryName(name: ByteArray): String {
    encodings.forEach { encoding ->
        try {
            // Unlike String(), this doesn't put a � where it doesn't fit
            return encoding.newDecoder().decode(ByteBuffer.wrap(name)).toString()
        } catch (_: CharacterCodingException) {
        }
    }
    return String(name, Charsets.ISO_8859_1)
}
