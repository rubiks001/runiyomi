package runiyomi.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.presentation.components.TabbedDialog
import eu.kanade.presentation.components.TabbedDialogPaddings
import tachiyomi.core.common.preference.Preference
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.CheckboxItem
import tachiyomi.presentation.core.components.HeadingItem
import tachiyomi.presentation.core.components.RadioItem
import tachiyomi.presentation.core.components.SettingsChipRow
import tachiyomi.presentation.core.components.SliderItem
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

@Composable
internal fun EpisodesSheet(state: PlayerViewModel.State, onDismissRequest: () -> Unit, onPick: (Episode) -> Unit) {
    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        val current = state.episodes.indexOfFirst { it.key == state.current?.key }
        LazyColumn(state = rememberLazyListState((current - 2).coerceAtLeast(0)), modifier = Modifier.padding(vertical = 8.dp)) {
            item { HeadingItem(MR.strings.player_episodes) }
            items(state.episodes, key = { it.key }) { episode ->
                RadioItem(
                    label = episode.name,
                    selected = episode.key == state.current?.key,
                    onClick = { onPick(episode) },
                )
            }
        }
    }
}

@Composable
internal fun TracksSheet(state: PlayerViewModel.State, viewModel: PlayerViewModel, onDismissRequest: () -> Unit) {
    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(modifier = Modifier.padding(vertical = 8.dp).verticalScroll(rememberScrollState())) {
            if (state.subtitleTracks.isNotEmpty()) {
                HeadingItem(MR.strings.player_subtitles)
                RadioItem(
                    label = stringResource(MR.strings.off),
                    selected = state.subtitleTracks.none { it.isSelected },
                    onClick = { viewModel.selectSubtitles(null) },
                )
                state.subtitleTracks.forEachIndexed { index, track ->
                    RadioItem(track.label(index), track.isSelected) { viewModel.selectSubtitles(track) }
                }
                val size by viewModel.preferences.subtitleSize.collectAsState()
                SliderItem(
                    value = size,
                    valueRange = PlayerPreferences.SubtitleSizeRange,
                    steps = with(PlayerPreferences.SubtitleSizeRange) { (last - first) / step - 1 },
                    label = stringResource(MR.strings.player_subtitle_size),
                    valueString = "$size%",
                    onChange = viewModel.preferences.subtitleSize::set,
                )
                CheckboxItem(
                    label = stringResource(MR.strings.player_subtitle_background),
                    pref = viewModel.preferences.subtitleBackground,
                )
            }
            if (state.soundTracks.isNotEmpty()) {
                HeadingItem(MR.strings.player_sound)
                state.soundTracks.forEachIndexed { index, track ->
                    val label = track.label(index)
                    RadioItem(
                        label = if (track.isSupported) label else stringResource(MR.strings.player_track_unsupported, label),
                        selected = track.isSelected,
                        onClick = { if (track.isSupported) viewModel.selectSound(track) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerViewModel.Track.label(index: Int) = name ?: stringResource(MR.strings.player_track, index + 1)

@Composable
internal fun SpeedSheet(state: PlayerViewModel.State, viewModel: PlayerViewModel, onDismissRequest: () -> Unit) {
    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(modifier = Modifier.padding(vertical = 8.dp)) { SpeedChips(state, viewModel) }
    }
}

@Composable
private fun SpeedChips(state: PlayerViewModel.State, viewModel: PlayerViewModel) {
    SettingsChipRow(MR.strings.player_speed) {
        PlayerPreferences.SpeedOptions.forEach {
            FilterChip(
                selected = it == state.speed,
                onClick = { viewModel.setSpeed(it) },
                label = { Text(formatSpeed(it)) },
            )
        }
    }
}

@Composable
private fun <T> PreferenceChips(
    title: StringResource,
    preference: Preference<T>,
    options: List<T>,
    label: @Composable (T) -> String,
) {
    val value by preference.collectAsState()
    SettingsChipRow(title) {
        options.forEach {
            FilterChip(selected = it == value, onClick = { preference.set(it) }, label = { Text(label(it)) })
        }
    }
}

@Composable
internal fun secondsLabel(seconds: Int) =
    if (seconds == 0) stringResource(MR.strings.off) else stringResource(MR.strings.player_seconds, seconds.toString())

@Composable
internal fun OptionsSheet(state: PlayerViewModel.State, viewModel: PlayerViewModel, onDismissRequest: () -> Unit) {
    val preferences = viewModel.preferences
    TabbedDialog(
        onDismissRequest = onDismissRequest,
        tabTitles = listOf(
            stringResource(MR.strings.player_tab_playing),
            stringResource(MR.strings.player_tab_gestures),
        ),
    ) { page ->
        Column(
            modifier = Modifier
                .padding(vertical = TabbedDialogPaddings.Vertical)
                .verticalScroll(rememberScrollState()),
        ) {
            when (page) {
                0 -> PlayingPage(state, viewModel)
                1 -> GesturesPage(preferences)
            }
        }
    }
}

@Composable
private fun PlayingPage(state: PlayerViewModel.State, viewModel: PlayerViewModel) {
    val preferences = viewModel.preferences
    SpeedChips(state, viewModel)
    PreferenceChips(MR.strings.player_fit, preferences.fit, PictureFit.entries) { stringResource(it.label) }
    PreferenceChips(MR.strings.player_rotation, preferences.rotation, PlayerRotation.entries) { stringResource(it.label) }
    SettingsChipRow(MR.strings.player_sleep) {
        val timer = state.sleepTimer
        FilterChip(
            selected = timer == null,
            onClick = { viewModel.setSleepTimer(null) },
            label = { Text(stringResource(MR.strings.off)) },
        )
        SleepMinutes.forEach { minutes ->
            FilterChip(
                selected = (timer as? PlayerViewModel.SleepTimer.At)?.minutes == minutes,
                onClick = { viewModel.setSleepMinutes(minutes) },
                label = { Text(stringResource(MR.strings.player_minutes, minutes)) },
            )
        }
        FilterChip(
            selected = timer == PlayerViewModel.SleepTimer.EndOfEpisode,
            onClick = { viewModel.setSleepTimer(PlayerViewModel.SleepTimer.EndOfEpisode) },
            label = { Text(stringResource(MR.strings.player_sleep_episode)) },
        )
    }
    CheckboxItem(
        label = stringResource(MR.strings.player_repeat),
        checked = state.isRepeating,
        onClick = viewModel::toggleRepeating,
    )
    if (!state.isClip) {
        CheckboxItem(stringResource(MR.strings.player_auto_next), preferences.autoNext)
        CheckboxItem(
            label = stringResource(MR.strings.player_bookmark),
            checked = state.isBookmarked,
            onClick = viewModel::toggleBookmark,
        )
        PreferenceChips(MR.strings.player_skip_intro, preferences.skipIntro, PlayerPreferences.SkipIntroOptions) {
            secondsLabel(it)
        }
    }
    CheckboxItem(stringResource(MR.strings.player_small_window_on_leave), preferences.smallWindowOnLeave)
}

@Composable
private fun GesturesPage(preferences: PlayerPreferences) {
    PreferenceChips(MR.strings.player_left_swipe, preferences.leftSwipe, SwipeAction.entries) { stringResource(it.label) }
    PreferenceChips(MR.strings.player_right_swipe, preferences.rightSwipe, SwipeAction.entries) { stringResource(it.label) }
    PreferenceChips(MR.strings.player_double_tap, preferences.doubleTapSeconds, PlayerPreferences.DoubleTapOptions) {
        secondsLabel(it)
    }
    PreferenceChips(MR.strings.player_hold_speed, preferences.holdSpeed, PlayerPreferences.HoldSpeedOptions) {
        holdSpeedLabel(it)
    }
    CheckboxItem(stringResource(MR.strings.player_double_tap_pauses), preferences.doubleTapPauses)
    CheckboxItem(stringResource(MR.strings.player_swipe_to_seek), preferences.swipeToSeek)
    CheckboxItem(stringResource(MR.strings.player_pinch_to_fill), preferences.pinchToFill)
    CheckboxItem(stringResource(MR.strings.player_remember_brightness), preferences.rememberBrightness)
}

@Composable
internal fun holdSpeedLabel(percent: Int) = if (percent == 0) stringResource(MR.strings.off) else formatSpeed(percent)

private val SleepMinutes = listOf(10, 20, 30, 45, 60, 90)
