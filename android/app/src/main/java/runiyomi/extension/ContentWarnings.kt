package runiyomi.extension

import eu.kanade.domain.source.service.SourcePreferences
import mihon.domain.extension.model.ContentWarning

object ContentWarnings {
    /** Up to 0.14.0 extensions of every rating were listed from the start. */
    private const val LAST_WITH_ALL = 53

    /**
     * New users only see 18+ extensions after turning them on. Nothing changes for others.
     * Call before the version that was used last is replaced by this one.
     */
    fun keep(lastVersionCode: Int, preferences: SourcePreferences) {
        val warnings = preferences.enabledContentWarnings
        if (lastVersionCode in 1..LAST_WITH_ALL && !warnings.isSet()) {
            warnings.set(ContentWarning.entries.toSet())
        }
    }
}
