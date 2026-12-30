package runiyomi.pages

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.io.IOException

/** The chapters whose pages the user rearranged or joined. Kept in the app, so the files on the phone stay as they are. */
@Inject
@SingleIn(AppScope::class)
class PageOrders(context: Context) {

    private val orders = Store(context, "page-orders.json", String.serializer())
    private val joins = Store(context, "page-joins.json", PageJoin.serializer())

    /** The names of the pages in the user's order, or null if they weren't rearranged. */
    fun get(chapterUrl: String): List<String>? = orders.get(chapterUrl)

    fun set(chapterUrl: String, names: List<String>?) = orders.set(chapterUrl, names)

    fun getJoins(chapterUrl: String): List<PageJoin> = joins.get(chapterUrl).orEmpty()

    fun setJoins(chapterUrl: String, joins: List<PageJoin>) = this.joins.set(chapterUrl, joins.ifEmpty { null })

    /** @param names pages that may be part of another joined page already, which this one then replaces. */
    @Synchronized
    fun join(chapterUrl: String, names: List<String>, layout: JoinLayout) {
        setJoins(chapterUrl, getJoins(chapterUrl).without(names) + PageJoin(names, layout))
    }

    @Synchronized
    fun separate(chapterUrl: String, names: List<String>) {
        setJoins(chapterUrl, getJoins(chapterUrl).without(names))
    }

    private fun List<PageJoin>.without(names: List<String>) = filter { join -> join.names.none { it in names } }

    fun move(oldUrl: String, newUrl: String) {
        orders.move(oldUrl, newUrl)
        joins.move(oldUrl, newUrl)
    }

    fun remove(chapterUrl: String) {
        orders.set(chapterUrl, null)
        joins.set(chapterUrl, null)
    }

    /** A list for some of the chapters, by their url. */
    private class Store<T>(context: Context, name: String, serializer: KSerializer<T>) {

        private val serializer = MapSerializer(String.serializer(), ListSerializer(serializer))
        private val file by lazy { File(context.filesDir, name) }

        private val lists: MutableMap<String, List<T>> by lazy {
            try {
                if (file.exists()) Json.decodeFromString(this.serializer, file.readText()).toMutableMap() else null
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
                null
            } ?: mutableMapOf()
        }

        @Synchronized
        fun get(chapterUrl: String): List<T>? = lists[chapterUrl]

        @Synchronized
        fun set(chapterUrl: String, list: List<T>?) {
            if (list == null) {
                if (lists.remove(chapterUrl) == null) return
            } else {
                lists[chapterUrl] = list
            }
            save()
        }

        @Synchronized
        fun move(oldUrl: String, newUrl: String) {
            lists[newUrl] = lists.remove(oldUrl) ?: return
            save()
        }

        private fun save() {
            try {
                // Under another name until it's complete, so the others aren't lost if this fails halfway
                val partial = File(file.path + ".part")
                partial.writeText(Json.encodeToString(serializer, lists.toMap()))
                if (!partial.renameTo(file)) throw IOException("Can't replace ${file.name}")
            } catch (e: IOException) {
                logcat(LogPriority.ERROR, e)
            }
        }
    }
}
