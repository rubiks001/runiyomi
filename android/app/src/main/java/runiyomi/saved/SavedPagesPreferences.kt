package runiyomi.saved

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.preference.getEnum

@Inject
@SingleIn(AppScope::class)
class SavedPagesPreferences(preferenceStore: PreferenceStore) {

    val sort: Preference<SavedPagesSort> = preferenceStore.getEnum("saved_pages_sort", SavedPagesSort.NEWEST)

    val groupByManga: Preference<Boolean> = preferenceStore.getBoolean("saved_pages_group_by_manga", true)

    /** 0 fits as many as the screen has room for. */
    val columns: Preference<Int> = preferenceStore.getInt("saved_pages_columns", 0)

    /** Shows whole pages instead of filling each square. */
    val showWholePages: Preference<Boolean> = preferenceStore.getBoolean("saved_pages_whole", false)
}
