package runiyomi.player

import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.preference.getEnum
import tachiyomi.i18n.MR

/** What a swipe up or down on one side of the screen changes. */
enum class SwipeAction(val label: StringResource) {
    VOLUME(MR.strings.player_volume),
    BRIGHTNESS(MR.strings.player_brightness),
    NOTHING(MR.strings.player_gesture_nothing),
}

/** How the picture uses the screen. */
enum class PictureFit(val label: StringResource) {
    FIT(MR.strings.player_fit_whole),
    FILL(MR.strings.player_fit_fill),
    STRETCH(MR.strings.player_fit_stretch),
}

enum class PlayerRotation(val label: StringResource) {
    VIDEO(MR.strings.player_rotation_video),
    PHONE(MR.strings.player_rotation_phone),
    LANDSCAPE(MR.strings.player_rotation_landscape),
    PORTRAIT(MR.strings.player_rotation_portrait),
}

enum class SoundStart(val label: StringResource) {
    REMEMBER(MR.strings.player_sound_remember),
    ON(MR.strings.player_sound_always),
    OFF(MR.strings.player_sound_never),
}

@Inject
@SingleIn(AppScope::class)
class PlayerPreferences(preferenceStore: PreferenceStore) {

    // region Playing

    /** 100 is the normal speed. */
    val speed: Preference<Int> = preferenceStore.getInt("player_speed", 100)

    val fit: Preference<PictureFit> = preferenceStore.getEnum("player_fit", PictureFit.FIT)

    val rotation: Preference<PlayerRotation> = preferenceStore.getEnum("player_rotation", PlayerRotation.VIDEO)

    val autoNext: Preference<Boolean> = preferenceStore.getBoolean("player_auto_next", true)

    /** How much of an episode has to be seen for it to count as watched, in percent. */
    val watchedAt: Preference<Int> = preferenceStore.getInt("player_watched_at", 95)

    /** What the button to skip the opening skips, in seconds. 0 hides the button. */
    val skipIntro: Preference<Int> = preferenceStore.getInt("player_skip_intro", 85)

    /** How long the controls stay, in seconds. 0 keeps them until the user taps the screen. */
    val hideControlsAfter: Preference<Int> = preferenceStore.getInt("player_hide_controls_after", 4)

    val smallWindowOnLeave: Preference<Boolean> = preferenceStore.getBoolean("player_small_window_on_leave", false)

    // endregion

    /** A picture of every video in the list of episodes. */
    val listPictures: Preference<Boolean> = preferenceStore.getBoolean("player_list_pictures", true)

    // region Sound and subtitles

    val soundStart: Preference<SoundStart> = preferenceStore.getEnum("player_sound_start", SoundStart.REMEMBER)

    /** Off until the user turns it on for the first time. */
    val isSoundOn: Preference<Boolean> = preferenceStore.getBoolean("player_sound_on", false)

    fun startsWithSound() = when (soundStart.get()) {
        SoundStart.REMEMBER -> isSoundOn.get()
        SoundStart.ON -> true
        SoundStart.OFF -> false
    }

    val showSubtitles: Preference<Boolean> = preferenceStore.getBoolean("player_subtitles", true)

    /** The languages the user picked last, so the next episode starts with the same ones. */
    val subtitleLanguage: Preference<String> = preferenceStore.getString("player_subtitle_language")

    val soundLanguage: Preference<String> = preferenceStore.getString("player_sound_language")

    /** In percent of the usual size. */
    val subtitleSize: Preference<Int> = preferenceStore.getInt("player_subtitle_size", 100)

    val subtitleBackground: Preference<Boolean> = preferenceStore.getBoolean("player_subtitle_background", false)

    // endregion

    // region Gestures

    /** 0 turns it off. */
    val doubleTapSeconds: Preference<Int> = preferenceStore.getInt("player_double_tap_seconds", 10)

    val doubleTapPauses: Preference<Boolean> = preferenceStore.getBoolean("player_double_tap_pauses", true)

    val leftSwipe: Preference<SwipeAction> = preferenceStore.getEnum("player_left_swipe", SwipeAction.BRIGHTNESS)

    val rightSwipe: Preference<SwipeAction> = preferenceStore.getEnum("player_right_swipe", SwipeAction.VOLUME)

    val swipeToSeek: Preference<Boolean> = preferenceStore.getBoolean("player_swipe_to_seek", true)

    /** The speed while a finger is held on the screen. 0 turns it off. */
    val holdSpeed: Preference<Int> = preferenceStore.getInt("player_hold_speed", 200)

    val pinchToFill: Preference<Boolean> = preferenceStore.getBoolean("player_pinch_to_fill", true)

    val rememberBrightness: Preference<Boolean> = preferenceStore.getBoolean("player_remember_brightness", false)

    /** From 0 to 100, or -1 to use the phone's. */
    val brightness: Preference<Int> = preferenceStore.getInt("player_brightness", -1)

    // endregion

    companion object {
        val SpeedOptions = listOf(25, 50, 75, 100, 125, 150, 175, 200, 250, 300)
        val HoldSpeedOptions = listOf(0, 125, 150, 200, 300)
        val DoubleTapOptions = listOf(0, 5, 10, 15, 20, 30, 60)
        val SkipIntroOptions = listOf(0, 30, 60, 75, 80, 85, 90, 120)
        val WatchedAtOptions = listOf(80, 85, 90, 95, 100)
        val HideControlsOptions = listOf(2, 3, 4, 6, 10, 0)
        val SubtitleSizeRange = 50..200 step 10
    }
}
