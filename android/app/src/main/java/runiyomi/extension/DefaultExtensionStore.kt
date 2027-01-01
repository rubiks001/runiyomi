package runiyomi.extension

import dev.zacsweers.metro.Inject
import eu.kanade.domain.base.BasePreferences
import eu.kanade.domain.source.service.SourcePreferences
import mihon.domain.extension.model.ContentWarning
import mihon.domain.extension.model.ExtensionStore
import mihon.domain.extension.repository.ExtensionStoreRepository

/**
 * The extension store that is there from the start. It's run by the Keiyoushi community, not by Runiyomi. It's added
 * once, so whoever removes it doesn't get it back.
 */
@Inject
class DefaultExtensionStore(
    private val repository: ExtensionStoreRepository,
    private val preferences: BasePreferences,
) {

    suspend fun addOnce() {
        if (preferences.addedDefaultStore.get()) return
        // Someone may have it already, also under another of its addresses
        if (repository.getAll().none { it.signingKey == STORE.signingKey }) repository.upsert(STORE)
        preferences.addedDefaultStore.set(true)
    }

    companion object {
        /** Up to 0.14.0 there was no store, and extensions of every rating were listed from the start. */
        private const val LAST_WITHOUT_STORE = 53

        // Written out so that it doesn't need a connection. It's refreshed from the address like any other.
        internal val STORE = ExtensionStore(
            indexUrl = "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.pb",
            name = "Keiyoushi",
            badgeLabel = "KEI",
            signingKey = "9add655a78e96c4ec7a53ef89dccb557cb5d767489fac5e785d671a5a75d4da2",
            contact = ExtensionStore.Contact(
                website = "https://keiyoushi.github.io",
                discord = "https://discord.gg/3FbCpdKbdY",
            ),
            isLegacy = false,
            extensionListUrl = null,
        )

        /**
         * New users only see 18+ extensions after turning them on, now that a list is there without looking for one.
         * Nothing changes for others. Call before the version that was used last is replaced by this one.
         */
        fun keepContentWarnings(lastVersionCode: Int, preferences: SourcePreferences) {
            val warnings = preferences.enabledContentWarnings
            if (lastVersionCode in 1..LAST_WITHOUT_STORE && !warnings.isSet()) {
                warnings.set(ContentWarning.entries.toSet())
            }
        }
    }
}
