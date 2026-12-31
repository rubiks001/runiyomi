package runiyomi.player

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.io.IOException

/**
 * Where the user is in a folder of videos. For a video that is a chapter of its own this is kept with the chapter, but
 * for a folder that only has room for which video it is.
 */
@Inject
@SingleIn(AppScope::class)
class EpisodePositions(context: Context) {

    @Serializable
    data class Position(val fileName: String, val seconds: Int)

    private val file by lazy { File(context.filesDir, "episode-positions.json") }

    private val positions: MutableMap<String, Position> by lazy {
        try {
            if (file.exists()) Json.decodeFromString<Map<String, Position>>(file.readText()).toMutableMap() else null
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
            null
        } ?: mutableMapOf()
    }

    @Synchronized
    fun get(chapterUrl: String): Position? = positions[chapterUrl]

    @Synchronized
    fun set(chapterUrl: String, position: Position?) {
        val previous = if (position == null) positions.remove(chapterUrl) else positions.put(chapterUrl, position)
        if (previous == position) return
        try {
            // Under another name until it's complete, so the others aren't lost if this fails halfway
            val partial = File(file.path + ".part")
            partial.writeText(Json.encodeToString(positions.toMap()))
            if (!partial.renameTo(file)) throw IOException("Can't replace ${file.name}")
        } catch (e: IOException) {
            logcat(LogPriority.ERROR, e)
        }
    }
}
