package runiyomi.account

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore

/** None of this is part of a backup, except for the switch. */
@Inject
@SingleIn(AppScope::class)
class AccountPreferences(store: PreferenceStore) {

    /** Empty when nobody is signed in. */
    val token: Preference<String> = store.getString(Preference.appStateKey("account_token"), "")

    /** The address someone signed in with, with most of it left out, or "google". Only to show it on this phone. */
    val door: Preference<String> = store.getString(Preference.appStateKey("account_door"), "")

    /** The whole address. It only goes along when the account is deleted, so that its owner gets an email about it. */
    val email: Preference<String> = store.getString(Preference.appStateKey("account_email"), "")

    /** Until when the account that was deleted here can come back, in milliseconds since 1970, or 0. */
    val goneAt: Preference<Long> = store.getLong(Preference.appStateKey("account_gone_at"), 0)

    /** Whether someone was signed out by the website, to say so once. */
    val wasSignedOut: Preference<Boolean> = store.getBoolean(Preference.appStateKey("account_was_signed_out"), false)

    val syncsByItself: Preference<Boolean> = store.getBoolean("account_sync_by_itself", true)

    /** When the phone and the account were the same for the last time, in milliseconds since 1970. */
    val lastSync: Preference<Long> = store.getLong(Preference.appStateKey("account_last_sync"), 0)

    /** When the website was asked for the last time, also if that didn't work. */
    val lastTry: Preference<Long> = store.getLong(Preference.appStateKey("account_last_try"), 0)

    /** When the changes that couldn't be saved yet can be, or 0. */
    val nextSave: Preference<Long> = store.getLong(Preference.appStateKey("account_next_save"), 0)

    /** What kept the last sync from working, or empty. See [SyncResult.Failed]. */
    val problem: Preference<String> = store.getString(Preference.appStateKey("account_problem"), "")

    /** Whether someone went to Google to create an account, not to sign in to one. */
    val googleIsNew: Preference<Boolean> = store.getBoolean(Preference.appStateKey("account_google_new"), false)

    /** The secret that only together with Google's answer signs in. Kept, as Android may close the app meanwhile. */
    val googleSecret: Preference<String> = store.getString(Preference.appStateKey("account_google_secret"), "")
}
