package tachiyomi.domain.storage.service

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.preference.getEnum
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

    /** Whether the folders with videos on the phone show too. Needs the permission to read videos. */
    val showPhoneVideos: Preference<Boolean> = preferenceStore.getBoolean(
        Preference.appStateKey("phone_videos"),
        false,
    )

    /** The folders with videos that were found last, as paths. */
    val phoneVideoFolders: Preference<Set<String>> = preferenceStore.getStringSet(
        Preference.appStateKey("phone_video_folders"),
        emptySet(),
    )

    /** The local manga the user hid, by their urls. */
    val hiddenLocalManga: Preference<Set<String>> = preferenceStore.getStringSet("hidden_local_manga", emptySet())

    /** What the cards of the folders are sorted by. */
    val folderShelfSort: Preference<FolderShelfSort> =
        preferenceStore.getEnum("folder_shelf_sort", FolderShelfSort.NAME)

    val folderShelfReversed: Preference<Boolean> = preferenceStore.getBoolean("folder_shelf_reversed", false)

    /** What the user filtered local manga by, which stays until it's changed or reset. */
    val localFilters: Preference<String> = preferenceStore.getString("local_filters", "")

    /** The order the user chose to keep for local manga. Empty for the usual one, by title. */
    val localOrder: Preference<String> = preferenceStore.getString("local_order", "")
}

enum class FolderShelfSort { NAME, CHANGED, SIZE }
