package eu.kanade.domain.ui

import android.text.format.DateFormat
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.ui.model.AppTheme
import eu.kanade.domain.ui.model.TabletUiMode
import eu.kanade.domain.ui.model.ThemeMode
import eu.kanade.domain.ui.model.TimeFormat
import logcat.LogPriority
import runiyomi.layout.AppLayout
import runiyomi.layout.ByLayout
import runiyomi.theme.OpeningMode
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.preference.getEnum
import tachiyomi.core.common.util.system.logcat
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.util.Locale

@Inject
@SingleIn(AppScope::class)
class UiPreferences(
    preferenceStore: PreferenceStore,
) {

    val themeMode: Preference<ThemeMode> = preferenceStore.getEnum("pref_theme_mode_key", ThemeMode.SYSTEM)

    val appTheme: Preference<AppTheme> = preferenceStore.getEnum(
        "pref_app_theme",
        AppTheme.DEFAULT,
    )

    val appLayout: Preference<AppLayout> = preferenceStore.getEnum("pref_app_layout", AppLayout.DEFAULT)

    /** Whether to ask once, after two weeks, how a layout is. */
    val askLayoutRating: Preference<Boolean> = preferenceStore.getBoolean("pref_ask_layout_rating", true)

    /** Whether to show what Rubiks tells everyone. An answer to a report of one's own always shows. */
    val showMessages: Preference<Boolean> = preferenceStore.getBoolean("pref_show_messages", true)

    /** Whether to ask the short questions of the website, each of them once. */
    val askSurveys: Preference<Boolean> = preferenceStore.getBoolean("pref_ask_surveys", true)

    /** Whether a manga's page says how long the rest of it takes. */
    val timeLeft: Preference<Boolean> = preferenceStore.getBoolean("pref_time_left", true)

    val openingAnimation: Preference<OpeningMode> =
        preferenceStore.getEnum("pref_opening_animation", OpeningMode.SHORT)

    /** A cube that shows for a moment what just happened. */
    val smallAnimations: Preference<Boolean> = preferenceStore.getBoolean("pref_small_animations", true)

    /** Whether the long opening was seen, which only plays once. */
    val shownLongOpening: Preference<Boolean> =
        preferenceStore.getBoolean(Preference.appStateKey("shown_long_opening"), false)

    val keepReading: Preference<ByLayout> = preferenceStore.getEnum("pref_keep_reading", ByLayout.AS_LAYOUT)

    /** Letters at the side of lists that are sorted by title. Was up to the layout before, unless it was set. */
    val sideLetters: Preference<Boolean> = preferenceStore.getObjectFromString(
        key = "pref_alphabet_bar",
        defaultValue = true,
        serializer = { (if (it) ByLayout.ALWAYS else ByLayout.NEVER).name },
        deserializer = { it != ByLayout.NEVER.name },
    )

    val foldUpdates: Preference<ByLayout> = preferenceStore.getEnum("pref_fold_updates", ByLayout.AS_LAYOUT)

    val themeDarkAmoled: Preference<Boolean> = preferenceStore.getBoolean("pref_theme_dark_amoled_key", false)

    val libraryThemeBox: Preference<Boolean> = preferenceStore.getBoolean("pref_library_theme_box", true)

    val relativeTime: Preference<Boolean> = preferenceStore.getBoolean("relative_time_v2", true)

    val dateFormat: Preference<String> = preferenceStore.getString("app_date_format", "")

    val timeFormat: Preference<TimeFormat> = preferenceStore.getEnum("app_time_format", TimeFormat.FOLLOW_LANGUAGE)

    val tabletUiMode: Preference<TabletUiMode> = preferenceStore.getEnum("tablet_ui_mode", TabletUiMode.AUTOMATIC)

    val imagesInDescription: Preference<Boolean> = preferenceStore.getBoolean("pref_render_images_description", true)

    companion object {
        fun dateFormat(format: String, locale: Locale): DateTimeFormatter = when (format) {
            "" -> DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale)
            else -> DateTimeFormatter.ofPattern(format, locale)
        }

        fun timeFormat(timeFormat: TimeFormat, locale: Locale, is24HourSystem: Boolean): DateTimeFormatter {
            val use24Hours = when (timeFormat) {
                TimeFormat.FOLLOW_LANGUAGE -> {
                    return DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
                }

                TimeFormat.FOLLOW_SYSTEM -> is24HourSystem
                TimeFormat.HOURS_24 -> true
                TimeFormat.HOURS_12 -> false
            }

            val skeleton = if (use24Hours) "Hm" else "hm"
            val pattern = DateFormat.getBestDateTimePattern(locale, skeleton)
            return try {
                DateTimeFormatter.ofPattern(pattern, locale)
            } catch (e: IllegalArgumentException) {
                val fallbackPattern = if (use24Hours) "HH:mm" else "h:mm a"
                logcat(LogPriority.ERROR, e) {
                    "Failed to apply best pattern ('$pattern'), falling back to '$fallbackPattern'"
                }
                DateTimeFormatter.ofPattern(fallbackPattern, locale)
            }
        }

        fun dateTimeFormat(
            dateFormat: String,
            timeFormat: TimeFormat,
            locale: Locale,
            is24HourSystem: Boolean,
        ): DateTimeFormatter {
            return DateTimeFormatterBuilder()
                .append(dateFormat(dateFormat, locale))
                .appendLiteral(' ')
                .append(timeFormat(timeFormat, locale, is24HourSystem))
                .toFormatter(locale)
        }
    }
}
