package tachiyomi.source.local.io

import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.io.IOException

/**
 * When each manga was first seen in the local folders, as Android can't tell when a folder was put there.
 * For what was already there the first time, the date the folder last changed is the best guess.
 */
class LocalAddedDates(private val file: File) {

    private var dates: MutableMap<String, Long>? = null

    /** Remembers what's new in [folders] and returns the dates of all of them by their address. */
    @Synchronized
    fun update(folders: List<LocalMangaFolder>, now: Long): Map<String, Long> {
        val isFirstTime = dates == null && !file.exists()
        val dates = dates ?: load().also { dates = it }
        val added = folders.filter { it.url !in dates }.associate { folder ->
            folder.url to (folder.directory.lastModified.takeIf { isFirstTime && it > 0 } ?: now)
        }
        if (added.isNotEmpty()) {
            dates += added
            try {
                file.appendText(added.entries.joinToString("") { (url, date) -> "$date $url\n" })
            } catch (e: IOException) {
                logcat(LogPriority.WARN, e)
            }
        }
        return dates.toMap()
    }

    private fun load(): MutableMap<String, Long> {
        val loaded = mutableMapOf<String, Long>()
        try {
            if (file.exists()) {
                file.forEachLine { line ->
                    val date = line.substringBefore(' ').toLongOrNull()
                    val url = line.substringAfter(' ', "")
                    if (date != null && url.isNotEmpty()) loaded[url] = date
                }
            }
        } catch (e: IOException) {
            logcat(LogPriority.WARN, e)
        }
        return loaded
    }
}
