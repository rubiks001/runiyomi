package tachiyomi.source.local.io

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.io.IOException

/**
 * Remembers what was found in each folder, so that only the ones that changed have to be looked into again.
 * Adding, removing or renaming a file changes the date of its folder, editing one doesn't.
 *
 * Every line of [file] is one entry and the last one of a folder counts, so adding to it stays quick.
 */
class LocalFolderIndex(private val file: File) {

    @Serializable
    private data class Entry(val folder: String, val modified: Long, val found: String? = null)

    private val entries: MutableMap<String, Entry> by lazy(::load)

    /** Whether [get] would answer from memory. */
    fun isKnown(folder: String, lastModified: Long): Boolean =
        synchronized(this) { entries[folder] }?.modified == lastModified

    /** What [find] found, null if nothing. It's only called if the folder isn't known as it is now. */
    fun get(folder: String, lastModified: Long, find: () -> String?): String? {
        // Not every storage app knows the date
        if (lastModified <= 0) return find()
        synchronized(this) { entries[folder] }
            ?.takeIf { it.modified == lastModified }
            ?.let { return it.found }

        val entry = Entry(folder, lastModified, find())
        synchronized(this) {
            entries[folder] = entry
            try {
                file.appendText(Json.encodeToString(entry) + "\n")
            } catch (e: IOException) {
                logcat(LogPriority.WARN, e)
            }
        }
        return entry.found
    }

    private fun load(): MutableMap<String, Entry> {
        val loaded = mutableMapOf<String, Entry>()
        try {
            if (!file.exists()) return loaded
            var lines = 0
            var damaged = false
            file.forEachLine { line ->
                lines++
                try {
                    val entry = Json.decodeFromString<Entry>(line)
                    loaded[entry.folder] = entry
                } catch (_: IllegalArgumentException) {
                    // Cut off when the app was closed while writing
                    damaged = true
                }
            }
            if (damaged || lines > 2 * loaded.size + 100) {
                file.writeText(loaded.values.joinToString("") { Json.encodeToString(it) + "\n" })
            }
        } catch (e: IOException) {
            logcat(LogPriority.WARN, e)
        }
        return loaded
    }
}
