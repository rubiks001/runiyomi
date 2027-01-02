package tachiyomi.core.common.storage

import java.io.File

interface FolderProvider {

    /** The app's own folder, which may not be there yet. */
    fun directory(): File

    fun uri(folder: File): String

    fun path(): String = uri(directory())

    /** What the app may do in [directory] without the user choosing a folder. */
    fun access(): FolderAccess
}

enum class FolderAccess {
    /** Up to Android 10 the user has to allow it first. */
    NOT_ALLOWED,

    /** From Android 11 on, files that others put there stay hidden. So do the app's own from before a reinstall. */
    OWN_FILES,

    ALL_FILES,
}
