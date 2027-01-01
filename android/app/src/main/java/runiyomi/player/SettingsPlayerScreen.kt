package runiyomi.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import eu.kanade.presentation.more.settings.Preference
import eu.kanade.presentation.more.settings.screen.SearchableSettings
import mihon.app.di.appGraph
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

object SettingsPlayerScreen : SearchableSettings {

    @ReadOnlyComposable
    @Composable
    override fun getTitleRes() = MR.strings.pref_category_player

    @Composable
    override fun getPreferences(): List<Preference> {
        val context = LocalContext.current
        val preferences = remember { context.appGraph.playerPreferences }
        return listOf(
            Preference.PreferenceItem.ListPreference(
                preference = preferences.speed,
                entries = PlayerPreferences.SpeedOptions.associateWith { formatSpeed(it) },
                title = stringResource(MR.strings.player_speed),
            ),
            Preference.PreferenceItem.SwitchPreference(
                preference = preferences.autoNext,
                title = stringResource(MR.strings.player_auto_next),
            ),
            Preference.PreferenceItem.SwitchPreference(
                preference = preferences.listPictures,
                title = stringResource(MR.strings.player_list_pictures),
            ),
            Preference.PreferenceItem.ListPreference(
                preference = preferences.soundStart,
                entries = SoundStart.entries.associateWith { stringResource(it.label) },
                title = stringResource(MR.strings.player_sound_start),
            ),
            getGestures(preferences),
            getSubtitles(preferences),
            getMore(preferences),
        )
    }

    @Composable
    private fun getGestures(preferences: PlayerPreferences) = Preference.PreferenceGroup(
        title = stringResource(MR.strings.player_tab_gestures),
        preferenceItems = listOf(
            Preference.PreferenceItem.ListPreference(
                preference = preferences.leftSwipe,
                entries = SwipeAction.entries.associateWith { stringResource(it.label) },
                title = stringResource(MR.strings.player_left_swipe),
            ),
            Preference.PreferenceItem.ListPreference(
                preference = preferences.rightSwipe,
                entries = SwipeAction.entries.associateWith { stringResource(it.label) },
                title = stringResource(MR.strings.player_right_swipe),
            ),
            Preference.PreferenceItem.ListPreference(
                preference = preferences.doubleTapSeconds,
                entries = PlayerPreferences.DoubleTapOptions.associateWith { secondsLabel(it) },
                title = stringResource(MR.strings.player_double_tap),
            ),
            Preference.PreferenceItem.ListPreference(
                preference = preferences.holdSpeed,
                entries = PlayerPreferences.HoldSpeedOptions.associateWith { holdSpeedLabel(it) },
                title = stringResource(MR.strings.player_hold_speed),
            ),
            Preference.PreferenceItem.SwitchPreference(
                preference = preferences.doubleTapPauses,
                title = stringResource(MR.strings.player_double_tap_pauses),
            ),
            Preference.PreferenceItem.SwitchPreference(
                preference = preferences.swipeToSeek,
                title = stringResource(MR.strings.player_swipe_to_seek),
            ),
            Preference.PreferenceItem.SwitchPreference(
                preference = preferences.pinchToFill,
                title = stringResource(MR.strings.player_pinch_to_fill),
            ),
        ),
    )

    @Composable
    private fun getSubtitles(preferences: PlayerPreferences) = Preference.PreferenceGroup(
        title = stringResource(MR.strings.player_subtitles),
        preferenceItems = listOf(
            Preference.PreferenceItem.SwitchPreference(
                preference = preferences.showSubtitles,
                title = stringResource(MR.strings.player_subtitles),
            ),
            Preference.PreferenceItem.SliderPreference(
                preference = preferences.subtitleSize,
                valueRange = PlayerPreferences.SubtitleSizeRange,
                title = stringResource(MR.strings.player_subtitle_size),
                valueText = { "$it%" },
            ),
            Preference.PreferenceItem.SwitchPreference(
                preference = preferences.subtitleBackground,
                title = stringResource(MR.strings.player_subtitle_background),
            ),
            Preference.PreferenceItem.InfoPreference(stringResource(MR.strings.player_subtitle_files)),
        ),
    )

    @Composable
    private fun getMore(preferences: PlayerPreferences) = Preference.PreferenceGroup(
        title = stringResource(MR.strings.pref_category_more_settings),
        preferenceItems = listOf(
            Preference.PreferenceItem.ListPreference(
                preference = preferences.fit,
                entries = PictureFit.entries.associateWith { stringResource(it.label) },
                title = stringResource(MR.strings.player_fit),
            ),
            Preference.PreferenceItem.ListPreference(
                preference = preferences.rotation,
                entries = PlayerRotation.entries.associateWith { stringResource(it.label) },
                title = stringResource(MR.strings.player_rotation),
            ),
            Preference.PreferenceItem.ListPreference(
                preference = preferences.skipIntro,
                entries = PlayerPreferences.SkipIntroOptions.associateWith { secondsLabel(it) },
                title = stringResource(MR.strings.player_skip_intro),
            ),
            Preference.PreferenceItem.ListPreference(
                preference = preferences.watchedAt,
                entries = PlayerPreferences.WatchedAtOptions.associateWith {
                    if (it == 100) stringResource(MR.strings.player_watched_at_end) else "$it%"
                },
                // The usual summary takes a % as the start of a placeholder
                subtitleProvider = { value, entries -> entries[value] },
                title = stringResource(MR.strings.player_watched_at),
            ),
            Preference.PreferenceItem.ListPreference(
                preference = preferences.hideControlsAfter,
                entries = PlayerPreferences.HideControlsOptions.associateWith {
                    if (it == 0) stringResource(MR.strings.player_hide_controls_tap) else secondsLabel(it)
                },
                title = stringResource(MR.strings.player_hide_controls),
            ),
            Preference.PreferenceItem.SwitchPreference(
                preference = preferences.smallWindowOnLeave,
                title = stringResource(MR.strings.player_small_window_on_leave),
            ),
            Preference.PreferenceItem.SwitchPreference(
                preference = preferences.rememberBrightness,
                title = stringResource(MR.strings.player_remember_brightness),
            ),
        ),
    )
}
