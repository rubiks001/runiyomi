package runiyomi.combine

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.model.Manga
import java.io.File
import java.io.IOException

/** Names a manga in a way that stays the same when the library is restored on another phone. */
@Serializable
data class MangaKey(val source: Long, val url: String)

val Manga.key get() = MangaKey(source, url)

/**
 * The same manga from several sources, shown as one.
 *
 * @param members in the order in which their chapters are preferred.
 * @param main the one that gives the title, the cover and everything else there is one of.
 */
@Serializable
data class CombinedGroup(val members: List<MangaKey>, val main: MangaKey = members.first())

/**
 * Which manga the user combined. The library itself keeps all of them with their own chapters, so they can be taken apart
 * again at any time. Kept in a file of the app, so the database stays the same as Mihon's.
 */
@Inject
@SingleIn(AppScope::class)
class CombinedManga(context: Context) {

    private val file by lazy { File(context.filesDir, "combined-manga.json") }

    private val mutableGroups by lazy { MutableStateFlow(load()) }
    val groups: StateFlow<List<CombinedGroup>> get() = mutableGroups

    fun find(key: MangaKey): CombinedGroup? = groups.value.find { key in it.members }

    /** Combines the manga of [group]. They leave the groups they were in. */
    fun add(group: CombinedGroup) = change { without(it, group.members) + group }

    fun addAll(groups: List<CombinedGroup>) = change { groups.fold(it) { all, group -> without(all, group.members) + group } }

    /** Has only these [groups], such as after they were changed on another phone. */
    fun replaceAll(groups: List<CombinedGroup>) = change { groups }

    fun remove(keys: Collection<MangaKey>) = change { without(it, keys) }

    /** Has [new] take the place of [old], such as after moving to another source. */
    fun replace(old: MangaKey, new: MangaKey) = change { groups ->
        if (groups.none { old in it.members }) return@change groups
        groups.map { group ->
            if (old !in group.members) return@map group.copy(members = group.members - new)
            val members = group.members.map { if (it == old) new else it }.distinct()
            CombinedGroup(members, if (group.main == old) new else group.main)
        }
    }

    private fun without(groups: List<CombinedGroup>, keys: Collection<MangaKey>): List<CombinedGroup> {
        return groups.map { group ->
            if (group.members.none { it in keys }) group else group.copy(members = group.members.filter { it !in keys })
        }
    }

    @Synchronized
    private fun change(change: (List<CombinedGroup>) -> List<CombinedGroup>) {
        val changed = change(mutableGroups.value).mapNotNull(::repair)
        if (changed == mutableGroups.value) return
        mutableGroups.value = changed
        try {
            // Under another name until it's complete, so the others aren't lost if this fails halfway
            val partial = File(file.path + ".part")
            partial.writeText(Json.encodeToString(changed))
            if (!partial.renameTo(file)) throw IOException("Can't replace ${file.name}")
        } catch (e: IOException) {
            logcat(LogPriority.ERROR, e)
        }
    }

    private fun load(): List<CombinedGroup> {
        return try {
            if (file.exists()) Json.decodeFromString<List<CombinedGroup>>(file.readText()).mapNotNull(::repair) else null
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
            null
        }.orEmpty()
    }

    /** One manga alone isn't a group. */
    private fun repair(group: CombinedGroup): CombinedGroup? {
        val members = group.members.distinct()
        if (members.size < 2) return null
        return CombinedGroup(members, group.main.takeIf { it in members } ?: members.first())
    }
}
