package runiyomi.translate

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.Buffer
import okio.ByteString.Companion.encodeUtf8
import java.io.File

/** What a bubble says, and what that means. */
@Serializable
data class Word(val original: String, val text: String)

/** [picture] is null when there was nothing to translate. */
class TranslatedPage(val picture: File?, val words: List<Word>)

/** The same picture in the same language by the same translator. Leaves the [image] as it is. */
fun pageKey(image: Buffer, source: String?, target: String, by: String): String = "${image.sha1().hex()}|$source|$target|$by".encodeUtf8().sha1().hex()

/** Keeps translated pages, so that going back to one takes no time and no one's AI credit. */
class TranslatedPages(private val folder: File, private val limit: Long) {

    @Serializable
    private class Kept(val words: List<Word>, val hasPicture: Boolean)

    fun find(key: String): TranslatedPage? = try {
        val info = File(folder, "$key.json")
        val kept = Json.decodeFromString<Kept>(info.readText())
        val picture = if (kept.hasPicture) File(folder, "$key.jpg").takeIf { it.exists() } ?: return null else null
        val now = System.currentTimeMillis()
        info.setLastModified(now)
        picture?.setLastModified(now)
        TranslatedPage(picture, kept.words)
    } catch (_: Exception) {
        // Not there, or the phone ran out of space halfway
        null
    }

    fun keep(key: String, picture: ByteArray?, words: List<Word>): TranslatedPage {
        folder.mkdirs()
        makeRoom(picture?.size?.toLong() ?: 0)
        val file = picture?.let { File(folder, "$key.jpg").apply { writeBytes(it) } }
        File(folder, "$key.json").writeText(Json.encodeToString(Kept(words, file != null)))
        return TranslatedPage(file, words)
    }

    private fun makeRoom(needed: Long) {
        val files = folder.listFiles().orEmpty().sortedBy { it.lastModified() }
        var size = files.sumOf { it.length() } + needed
        for (file in files) {
            if (size <= limit) break
            size -= file.length()
            file.delete()
        }
    }

    val size: Long get() = folder.listFiles().orEmpty().sumOf { it.length() }

    fun clear() {
        folder.listFiles().orEmpty().forEach(File::delete)
    }
}
