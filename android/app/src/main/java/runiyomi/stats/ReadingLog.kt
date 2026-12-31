package runiyomi.stats

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.io.IOException
import java.time.ZoneId
import kotlin.time.Instant
import kotlin.time.toJavaInstant

/**
 * What was read when and for how long, for statistics over time. The history only knows the last time of each chapter.
 *
 * It never leaves the phone. Nothing may be added in incognito mode, and what is removed from the history is removed
 * here too.
 */
@Inject
@SingleIn(AppScope::class)
class ReadingLog(context: Context) {

    data class Entry(val at: Instant, val mangaId: Long, val chapterId: Long, val seconds: Long)

    // A file for each year with a line for each time, so adding one doesn't have to read the others
    private val folder = File(context.filesDir, "reading")
    private val lock = Mutex()

    suspend fun add(mangaId: Long, chapterId: Long, at: Instant, millis: Long) = change {
        // Shorter is only leafing through
        val seconds = millis / 1000
        if (seconds < MIN_SECONDS) return@change
        folder.mkdirs()
        val year = at.toJavaInstant().atZone(ZoneId.systemDefault()).year
        File(folder, "$year.txt").appendText("${at.epochSeconds} $mangaId $chapterId $seconds\n")
    }

    suspend fun removeManga(mangaId: Long) = remove { it.mangaId == mangaId }

    suspend fun removeChapter(chapterId: Long) = remove { it.chapterId == chapterId }

    suspend fun clear() = change { folder.deleteRecursively() }

    suspend fun getYear(year: Int): List<Entry> = withContext(Dispatchers.IO) {
        lock.withLock { File(folder, "$year.txt").takeIf { it.exists() }?.let(::read).orEmpty() }
    }

    private suspend fun remove(matches: (Entry) -> Boolean) = change {
        folder.listFiles().orEmpty().filter { it.extension == "txt" }.forEach { file ->
            val entries = read(file)
            val kept = entries.filterNot(matches)
            if (kept.size == entries.size) return@forEach
            val new = File(folder, "${file.name}.new")
            new.writeText(
                kept.joinToString("") {
                    "${it.at.epochSeconds} ${it.mangaId} ${it.chapterId} ${it.seconds}\n"
                },
            )
            if (!new.renameTo(file)) throw IOException("Can't replace ${file.name}")
        }
    }

    /** Skips lines that were cut off, such as when the battery ran out. */
    private fun read(file: File) = file.readLines().mapNotNull { line ->
        val parts = line.split(' ').mapNotNull { it.toLongOrNull() }
        if (parts.size != 4) return@mapNotNull null
        Entry(Instant.fromEpochSeconds(parts[0]), parts[1], parts[2], parts[3])
    }

    private suspend fun change(block: () -> Unit) = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                block()
            } catch (e: IOException) {
                logcat(LogPriority.ERROR, e)
            }
        }
    }

    private companion object {
        const val MIN_SECONDS = 5
    }
}
