package runiyomi.pages

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.Json
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.io.IOException

/** The chapters whose pages the user rearranged. Kept in the app, so the files on the phone stay as they are. */
@Inject
@SingleIn(AppScope::class)
class PageOrders(context: Context) {

    private val file by lazy { File(context.filesDir, "page-orders.json") }

    private val orders: MutableMap<String, List<String>> by lazy {
        try {
            if (file.exists()) Json.decodeFromString<Map<String, List<String>>>(file.readText()).toMutableMap() else null
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
            null
        } ?: mutableMapOf()
    }

    /** The names of the pages in the user's order, or null if they weren't rearranged. */
    @Synchronized
    fun get(chapterUrl: String): List<String>? = orders[chapterUrl]

    @Synchronized
    fun set(chapterUrl: String, names: List<String>?) {
        if (names == null) {
            if (orders.remove(chapterUrl) == null) return
        } else {
            orders[chapterUrl] = names
        }
        save()
    }

    @Synchronized
    fun move(oldUrl: String, newUrl: String) {
        orders[newUrl] = orders.remove(oldUrl) ?: return
        save()
    }

    private fun save() {
        try {
            // Under another name until it's complete, so the others aren't lost if this fails halfway
            val partial = File(file.path + ".part")
            partial.writeText(Json.encodeToString(orders.toMap()))
            if (!partial.renameTo(file)) throw IOException("Can't replace ${file.name}")
        } catch (e: IOException) {
            logcat(LogPriority.ERROR, e)
        }
    }
}
