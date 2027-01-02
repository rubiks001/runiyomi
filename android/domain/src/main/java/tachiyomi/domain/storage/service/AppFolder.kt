package tachiyomi.domain.storage.service

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import tachiyomi.core.common.storage.FolderAccess
import tachiyomi.core.common.storage.FolderProvider
import java.io.File

/** The app's own folder for downloads, backups and local manga, so that nobody has to choose one. */
@Inject
@SingleIn(AppScope::class)
class AppFolder(
    private val provider: FolderProvider,
    private val preferences: StoragePreferences,
) {

    /**
     * @property default the folder the app would make, or has made.
     * @property before one that is there already, for example from before a reinstall, and hides what's in it.
     */
    data class Places(val default: File, val before: File?)

    fun look(): Places {
        val folder = provider.directory()
        val isInUse = preferences.baseStorageDirectory.let { it.isSet() && it.get() == provider.uri(folder) }
        val isHidden = provider.access() == FolderAccess.OWN_FILES && folder.exists() && !isInUse
        if (!isHidden) return Places(default = folder, before = null)
        val others = generateSequence(2) { it + 1 }.map { File(folder.parentFile, "${folder.name} $it") }
        return Places(default = others.first { !it.exists() }, before = folder)
    }

    /** Whether [use] works without asking the user for the permission. */
    fun isAllowed(): Boolean = provider.access() != FolderAccess.NOT_ALLOWED

    /** Makes [folder] if needed, and keeps everything in it from now on. */
    fun use(folder: File): Boolean {
        if (!folder.isDirectory && !folder.mkdirs()) return false
        preferences.baseStorageDirectory.set(provider.uri(folder))
        return true
    }

    /** Whether files that the user copied into the storage location at [uri] can't be seen. */
    fun hidesFiles(uri: String): Boolean {
        return uri.startsWith("file:") && provider.access() == FolderAccess.OWN_FILES
    }
}
