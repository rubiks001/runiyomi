package runiyomi.trash

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore

@Inject
@SingleIn(AppScope::class)
class TrashPreferences(preferenceStore: PreferenceStore) {

    /** Without it, files are deleted right away. */
    val isEnabled: Preference<Boolean> = preferenceStore.getBoolean("trash_enabled", true)

    /** How many days deleted files stay in the trash. 0 keeps them until the user empties it. */
    val keepDays: Preference<Int> = preferenceStore.getInt("trash_keep_days", 30)

    val lastCleanup: Preference<Long> = preferenceStore.getLong(Preference.appStateKey("trash_last_cleanup"), 0)

    companion object {
        val KeepDaysOptions = listOf(7, 14, 30, 90, 0)
    }
}
