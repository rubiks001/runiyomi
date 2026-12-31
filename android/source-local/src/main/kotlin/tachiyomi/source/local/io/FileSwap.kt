package tachiyomi.source.local.io

import android.content.Context
import com.hippo.unifile.UniFile
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.IOException

/**
 * Replaces a file with a new version of it, in a way that never loses both. New files are written as [NEW], which is
 * hidden. The old one is set aside until the new one has its name, so if the app is stopped at any moment, listing the
 * folder the next time puts everything right.
 */
object FileSwap {

    const val NEW = ".runiyomi-new.part"
    private const val OLD_PREFIX = ".runiyomi-"
    private const val OLD_SUFFIX = ".old"
    private const val DAY = 24 * 60 * 60 * 1000L

    /** Puts [new] in the place of [old], which is called [name]. */
    @Synchronized
    fun replace(old: UniFile, new: UniFile, name: String) {
        if (!old.renameTo(OLD_PREFIX + name + OLD_SUFFIX)) throw IOException("Can't set $name aside")
        if (!new.renameTo(name)) {
            old.renameTo(name)
            throw IOException("Can't replace $name")
        }
        // If this fails, it's tried again when the folder is listed
        old.delete()
    }

    /** Lists the folder, after finishing or taking back what was interrupted. */
    @Synchronized
    fun list(folder: UniFile, context: Context): List<LocalFile> {
        val files = folder.listLocalFiles(context)
        // Left behind when the app was stopped. A newer one may still be written.
        files.find { it.name == NEW && it.lastModified < System.currentTimeMillis() - DAY }?.file?.delete()
        val aside = files.filter { it.name.startsWith(OLD_PREFIX) && it.name.endsWith(OLD_SUFFIX) }
        if (aside.isEmpty()) return files
        val names = files.mapTo(mutableSetOf()) { it.name }
        aside.forEach { old ->
            val name = old.name.removePrefix(OLD_PREFIX).removeSuffix(OLD_SUFFIX)
            logcat(LogPriority.WARN) { "Finishing the change of $name" }
            if (name in names) old.file?.delete() else old.file?.renameTo(name)
        }
        return folder.listLocalFiles(context)
    }
}
