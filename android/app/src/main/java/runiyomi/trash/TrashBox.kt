package runiyomi.trash

import android.content.Context
import com.hippo.unifile.UniFile
import kotlinx.serialization.json.Json
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.source.local.io.LocalFile
import tachiyomi.source.local.io.LocalMangaUrl
import tachiyomi.source.local.io.listLocalFiles
import tachiyomi.source.local.io.moveTo
import java.io.IOException
import java.util.UUID

/**
 * A hidden folder in [root] for what was deleted from it. Being on the same storage, files can be moved there and
 * back without copying them. Every deletion has a folder of its own:
 *
 *     .runiyomi-trash/1767120000000-1a2b3c4d/info.json     a [TrashNote]
 *     .runiyomi-trash/1767120000000-1a2b3c4d/files/...
 *
 * @param id tells the boxes apart.
 */
class TrashBox(private val context: Context, val id: String, val root: UniFile) {

    class Entry(
        val id: String,
        val note: TrashNote,
        internal val directory: UniFile,
        internal val content: UniFile,
        /** Only what is still there, by name. */
        internal val files: Map<String, LocalFile>,
    )

    /**
     * Makes a new entry and has [put] bring each of the [names] into its folder.
     *
     * @return the ones that made it. The others are still where they were.
     */
    fun add(note: TrashNote, names: List<String>, put: (name: String, content: UniFile) -> Unit): Set<String> {
        val box = root.createDirectory(NAME) ?: throw IOException("Can't make the trash folder")
        val entry = box.createDirectory("${note.deletedAt}-${UUID.randomUUID().toString().take(8)}")
            ?: throw IOException("Can't add to the trash")
        val moved = mutableSetOf<String>()
        try {
            // First, so there are never files that nobody knows about
            val file = entry.createFile(NOTE) ?: throw IOException("Can't add to the trash")
            file.openOutputStream().use { it.write(json.encodeToString(note).toByteArray()) }
            val content = entry.createDirectory(CONTENT) ?: throw IOException("Can't add to the trash")
            names.forEach { name ->
                try {
                    put(name, content)
                    moved += name
                } catch (e: Exception) {
                    logcat(LogPriority.ERROR, e) { "Can't move $name to the trash" }
                }
            }
        } finally {
            if (moved.isEmpty()) entry.delete()
        }
        return moved
    }

    fun list(): List<Entry> {
        return find()?.listLocalFiles(context).orEmpty().filter { it.isDirectory }.mapNotNull { entry ->
            try {
                open(entry)
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Can't read ${entry.name} in the trash" }
                null
            }
        }
    }

    private fun open(entry: LocalFile): Entry? {
        val directory = entry.file ?: return null
        val inside = directory.listLocalFiles(context)
        val note = inside.find { it.name == NOTE }?.file ?: return null
        val content = inside.find { it.name == CONTENT && it.isDirectory }?.file ?: return null
        return Entry(
            id = entry.name,
            note = note.openInputStream().use { json.decodeFromString(it.readBytes().decodeToString()) },
            directory = directory,
            content = content,
            files = content.listLocalFiles(context).associateBy { it.name },
        )
    }

    /**
     * Moves the files called [names] to the folder [target]. If there's something else with that name by now,
     * the restored one gets a number.
     *
     * @return what they're called now, by the name they had.
     */
    fun takeOut(entry: Entry, names: List<String>, target: UniFile): Map<String, String> {
        val taken = target.listLocalFiles(context).mapTo(mutableSetOf()) { it.name.lowercase() }
        val restored = mutableMapOf<String, String>()
        names.mapNotNull(entry.files::get).forEach { trashed ->
            val file = trashed.file ?: throw IOException("${trashed.name} is gone")
            val name = freeName(trashed.name, trashed.isDirectory, taken)
            if (name != trashed.name && !file.renameTo(name)) throw IOException("Can't rename ${trashed.name}")
            file.moveTo(context, name, from = entry.content, to = target)
            taken += name.lowercase()
            restored[trashed.name] = name
        }
        deleteIfEmpty(entry)
        return restored
    }

    /** Deletes the files forever. */
    fun delete(entry: Entry, names: List<String>): Boolean {
        val succeeded = names.mapNotNull(entry.files::get).map { it.file?.delete() == true }.all { it }
        deleteIfEmpty(entry)
        return succeeded
    }

    fun delete(entry: Entry): Boolean = entry.directory.delete()

    /** Deletes everything in the trash forever, also what can't be read any more. */
    fun empty(): Boolean = find()?.delete() != false

    private fun find(): UniFile? = root.findFile(NAME)?.takeIf { it.isDirectory }

    private fun deleteIfEmpty(entry: Entry) {
        if (entry.content.listLocalFiles(context).isEmpty()) entry.directory.delete()
    }

    companion object {
        const val NAME = ".runiyomi-trash"
        private const val NOTE = "info.json"
        private const val CONTENT = "files"

        private val json = Json { ignoreUnknownKeys = true }

        /** [name], or "[name] (2)" and so on if it's in [taken], which has the names in lower case. */
        internal fun freeName(name: String, isDirectory: Boolean, taken: Set<String>): String {
            check(LocalMangaUrl.isPlainFileName(name))
            val extension = if (isDirectory || '.' !in name) "" else "." + name.substringAfterLast('.')
            val title = name.removeSuffix(extension)
            return sequenceOf(name)
                .plus(generateSequence(2) { it + 1 }.map { "$title ($it)$extension" })
                .first { it.lowercase() !in taken }
        }
    }
}
