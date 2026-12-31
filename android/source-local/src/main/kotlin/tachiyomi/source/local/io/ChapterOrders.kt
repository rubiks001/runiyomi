package tachiyomi.source.local.io

import kotlinx.serialization.json.Json
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.io.IOException

/**
 * The manga whose chapters the user rearranged, by url. Each has the names of its chapters from first to last.
 * Kept in the app, so the files on the phone stay as they are.
 */
class ChapterOrders(private val file: File) {

    private val orders: MutableMap<String, List<String>> by lazy {
        try {
            if (file.exists()) Json.decodeFromString<Map<String, List<String>>>(file.readText()).toMutableMap() else null
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
            null
        } ?: mutableMapOf()
    }

    @Synchronized
    fun get(mangaUrl: String): List<String>? = orders[mangaUrl]

    /** @param names null for the usual order. */
    @Synchronized
    fun set(mangaUrl: String, names: List<String>?) {
        if (names == orders[mangaUrl]) return
        if (names == null) orders.remove(mangaUrl) else orders[mangaUrl] = names
        try {
            // Under another name until it's complete, so the others aren't lost if this fails halfway
            val partial = File(file.path + ".part")
            partial.writeText(Json.encodeToString(orders.toMap()))
            if (!partial.renameTo(file)) throw IOException("Can't replace ${file.name}")
        } catch (e: IOException) {
            logcat(LogPriority.ERROR, e)
        }
    }

    /** Has [newName] take the place of the first of the [oldNames]. */
    @Synchronized
    fun replace(mangaUrl: String, oldNames: List<String>, newName: String) {
        val names = get(mangaUrl) ?: return
        val first = names.indexOfFirst { it in oldNames }
        if (first < 0) return
        val changed = names.toMutableList().also { it[first] = newName }
        set(mangaUrl, changed.filterIndexed { index, name -> index == first || (name !in oldNames && name != newName) })
    }
}
