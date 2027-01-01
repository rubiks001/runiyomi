package eu.kanade.domain.base

import android.content.Context
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.util.system.GLUtil
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.i18n.MR

@Inject
@SingleIn(AppScope::class)
class BasePreferences(
    val context: Context,
    preferenceStore: PreferenceStore,
) {

    val downloadedOnly: Preference<Boolean> = preferenceStore.getBoolean(
        Preference.appStateKey("pref_downloaded_only"),
        false,
    )

    val incognitoMode: Preference<Boolean> = preferenceStore.getBoolean(Preference.appStateKey("incognito_mode"), false)

    val extensionInstaller: ExtensionInstallerPreference = ExtensionInstallerPreference(context, preferenceStore)

    val shownOnboardingFlow: Preference<Boolean> = preferenceStore.getBoolean(
        Preference.appStateKey("onboarding_complete"),
        false,
    )

    /** Whether someone new was asked which language the app should be in. */
    val choseLanguage: Preference<Boolean> = preferenceStore.getBoolean(Preference.appStateKey("chose_language"), false)

    enum class ExtensionInstaller(val titleRes: StringResource, val requiresSystemPermission: Boolean) {
        LEGACY(MR.strings.ext_installer_legacy, true),
        PACKAGEINSTALLER(MR.strings.ext_installer_packageinstaller, true),
        SHIZUKU(MR.strings.ext_installer_shizuku, false),
        PRIVATE(MR.strings.ext_installer_private, false),
    }

    val displayProfile: Preference<String> = preferenceStore.getString("pref_display_profile_key", "")

    val hardwareBitmapThreshold: Preference<Int> = preferenceStore.getInt(
        "pref_hardware_bitmap_threshold",
        GLUtil.SAFE_TEXTURE_LIMIT,
    )

    val installationId: Preference<String> = preferenceStore.getString(Preference.appStateKey("installation_id"), "")

    val skippedAppUpdate: Preference<String> = preferenceStore.getString(
        Preference.appStateKey("skipped_app_update"),
        "",
    )

    /** Whether to look for new versions of the app and tell the user about them. */
    val appUpdateNotices: Preference<Boolean> = preferenceStore.getBoolean("app_update_notices", true)

    /** Whether the notes of the version the user updated to are still to be shown. */
    val showWhatsNew: Preference<Boolean> = preferenceStore.getBoolean(Preference.appStateKey("show_whats_new"), false)

    /** Whether the user was asked to allow notifications, apart from the first setup. */
    val askedForNotifications: Preference<Boolean> = preferenceStore.getBoolean(
        Preference.appStateKey("asked_for_notifications"),
        false,
    )

    /** Whether the extension store that comes with the app was added. It stays away if the user removes it. */
    val addedDefaultStore: Preference<Boolean> = preferenceStore.getBoolean(
        Preference.appStateKey("added_default_store"),
        false,
    )

    /** The last version the user was told about, so that they only hear of it once. */
    val appUpdateTold: Preference<String> = preferenceStore.getString(Preference.appStateKey("app_update_told"), "")

    /** The update being downloaded and its random mark, so that trying again isn't counted as another download. */
    val appUpdateMark: Preference<String> = preferenceStore.getString(Preference.appStateKey("app_update_mark"), "")
}
