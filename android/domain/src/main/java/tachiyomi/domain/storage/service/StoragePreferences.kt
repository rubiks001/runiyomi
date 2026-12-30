package tachiyomi.domain.storage.service

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.storage.FolderProvider

@Inject
@SingleIn(AppScope::class)
class StoragePreferences(
    folderProvider: FolderProvider,
    preferenceStore: PreferenceStore,
) {

    val baseStorageDirectory: Preference<String> = preferenceStore.getString(
        Preference.appStateKey("storage_dir"),
        folderProvider.path(),
    )

    /** More folders the local source reads, besides the one in the storage location. */
    val localFolders: Preference<Set<String>> = preferenceStore.getStringSet(
        Preference.appStateKey("local_folders"),
        emptySet(),
    )

    /** The order the user chose to keep for local manga. Empty for the usual one, by title. */
    val localOrder: Preference<String> = preferenceStore.getString("local_order", "")
}
