package tachiyomi.core.common.util.system

object VideoUtil {

    private val extensions = setOf("mp4", "m4v", "mov", "webm", "mkv", "3gp", "avi", "ts")

    /** Goes by the name alone, as looking inside every file would make long chapters slow to open. */
    fun isVideo(name: String?): Boolean {
        return name != null && name.substringAfterLast('.', "").lowercase() in extensions
    }
}
