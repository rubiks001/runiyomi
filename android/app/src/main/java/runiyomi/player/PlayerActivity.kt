package runiyomi.player

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Rational
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import dev.icerock.moko.resources.StringResource
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.base.activity.BaseActivity
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.tachiyomi.util.view.setComposeContent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import mihon.app.di.AppGraph
import mihon.core.metro.metroGraph
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import kotlin.math.roundToInt

/** Shows videos on the whole screen, with episodes and gestures of its own instead of pages. */
class PlayerActivity : BaseActivity(), PlayerWindow {

    companion object {
        private const val ACTION_CONTROL = "runiyomi.player.CONTROL"
        private const val EXTRA_CONTROL = "control"
        private const val EXTRA_TO_TRASH = "to_trash"

        fun newIntent(context: Context, mangaId: Long, chapterId: Long): Intent {
            return Intent(context, PlayerActivity::class.java)
                .putExtra(PlayerViewModel.EXTRA_MANGA, mangaId)
                .putExtra(PlayerViewModel.EXTRA_CHAPTER, chapterId)
        }

        /** Plays a clip from a chapter. The result says how far it got, see [getPosition]. */
        fun newClipIntent(
            context: Context,
            uri: Uri,
            title: String,
            position: Long,
            fileName: String?,
            canRemove: Boolean,
        ): Intent {
            return Intent(context, PlayerActivity::class.java)
                .putExtra(PlayerViewModel.EXTRA_CLIP, uri.toString())
                .putExtra(PlayerViewModel.EXTRA_TITLE, title)
                .putExtra(PlayerViewModel.EXTRA_POSITION, position)
                .putExtra(PlayerViewModel.EXTRA_FILE_NAME, fileName)
                .putExtra(PlayerViewModel.EXTRA_CAN_REMOVE, canRemove)
        }

        /** Whether the user wants the clip in the trash or deleted for good. Null if it stays. */
        fun getRemoval(result: Intent): Boolean? =
            if (result.hasExtra(EXTRA_TO_TRASH)) result.getBooleanExtra(EXTRA_TO_TRASH, true) else null

        fun getPosition(result: Intent): Long = result.getLongExtra(PlayerViewModel.EXTRA_POSITION, 0)
    }

    private enum class Control { PREVIOUS, TOGGLE, NEXT }

    private val graph: AppGraph by lazy { metroGraph() }
    private val viewModel by viewModels<PlayerViewModel> { graph.viewModelFactory }
    private val preferences get() = viewModel.preferences

    private val insetsController by lazy { WindowCompat.getInsetsController(window, window.decorView) }
    private val audioManager by lazy { getSystemService<AudioManager>()!! }
    private val isSmallWindow = MutableStateFlow(false)
    private val hasSmallWindow by lazy {
        packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    private var clipRemoval: Boolean? = null

    private val androidQuestion = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        viewModel.onAndroidAnswered(isRemoved = it.resultCode == RESULT_OK)
    }

    /** The buttons in the small window. */
    private val controlReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (Control.entries.getOrNull(intent.getIntExtra(EXTRA_CONTROL, -1))) {
                Control.PREVIOUS -> viewModel.playPrevious()
                Control.TOGGLE -> viewModel.togglePlaying()
                Control.NEXT -> viewModel.playNext()
                null -> {}
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        registerSecureActivity(this)
        // The video is dark in the light theme too
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
        insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (preferences.rememberBrightness.get() && preferences.brightness.get() >= 0) {
            brightness = preferences.brightness.get() / 100f
        }
        volumeControlStream = AudioManager.STREAM_MUSIC

        ContextCompat.registerReceiver(
            this,
            controlReceiver,
            IntentFilter(ACTION_CONTROL),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        setComposeContent {
            val isSmall by isSmallWindow.collectAsState()
            PlayerScreen(viewModel, window = this, isSmallWindow = isSmall)
        }

        viewModel.state.map { it.chapterToRead }
            .distinctUntilChanged()
            .filterNotNull()
            .onEach {
                startActivity(ReaderActivity.newIntent(this, it.mangaId, it.chapterId))
                finish()
            }
            .launchIn(lifecycleScope)

        viewModel.events.flowWithLifecycle(lifecycle).onEach(::onEvent).launchIn(lifecycleScope)

        combine(preferences.rotation.changes(), viewModel.state.map { it.ratio }.distinctUntilChanged(), ::Pair)
            .distinctUntilChanged()
            .onEach { (rotation, ratio) -> applyRotation(rotation, ratio) }
            .launchIn(lifecycleScope)

        if (hasSmallWindow) {
            combine(
                viewModel.state.map { listOf(it.ratio, it.isPlaying, it.previous != null, it.next != null) },
                preferences.smallWindowOnLeave.changes(),
                ::Pair,
            )
                .distinctUntilChanged()
                .onEach { setPictureInPictureParams(createSmallWindowParams()) }
                .launchIn(lifecycleScope)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.openAgain(intent)
    }

    override fun onStop() {
        super.onStop()
        viewModel.onLeft()
    }

    override fun onDestroy() {
        unregisterReceiver(controlReceiver)
        super.onDestroy()
    }

    override fun finish() {
        if (viewModel.state.value.isClip) {
            val position = if (viewModel.state.value.isEnded) 0L else viewModel.position.value
            val result = Intent().putExtra(PlayerViewModel.EXTRA_POSITION, position)
            clipRemoval?.let { result.putExtra(EXTRA_TO_TRASH, it) }
            setResult(RESULT_OK, result)
        }
        super.finish()
    }

    override fun close() = finish()

    private fun onEvent(event: PlayerViewModel.Event) {
        when (event) {
            is PlayerViewModel.Event.AskAndroid ->
                androidQuestion.launch(IntentSenderRequest.Builder(event.request).build())
            is PlayerViewModel.Event.RemoveClip -> {
                clipRemoval = event.toTrash
                finish()
            }
            is PlayerViewModel.Event.Removed -> {
                // The app's own trash offers to undo it, which says enough
                if (!event.toTrash) toast(MR.strings.trash_deleted)
                if (event.toTrash && event.isOnPhone) toast(MR.strings.video_in_phone_trash)
                if (event.isLast) finish()
            }
            PlayerViewModel.Event.RemovingFailed -> toast(MR.strings.local_delete_failed)
        }
    }

    // region Screen

    override var brightness: Float
        get() = window.attributes.screenBrightness.takeIf { it >= 0 }
            ?: (Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f).coerceIn(0f, 1f)
        set(value) {
            // At 0 some phones turn the screen off
            window.attributes = window.attributes.apply { screenBrightness = value.coerceIn(0.01f, 1f) }
            if (preferences.rememberBrightness.get()) preferences.brightness.set((value * 100).roundToInt())
        }

    override var volume: Float
        get() = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume
        set(value) {
            val step = (value * maxVolume).roundToInt()
            if (step == audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)) return
            try {
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0)
            } catch (_: SecurityException) {
                // Not allowed in some "do not disturb" modes
            }
        }

    private val maxVolume get() = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)

    override fun showBars(isShown: Boolean) {
        val bars = WindowInsetsCompat.Type.systemBars()
        if (isShown) insetsController.show(bars) else insetsController.hide(bars)
    }

    private fun applyRotation(rotation: PlayerRotation, ratio: Float?) {
        requestedOrientation = when (rotation) {
            PlayerRotation.VIDEO -> when {
                // Doesn't turn before the first video is known, or it could turn twice
                ratio == null -> return
                ratio > 1f -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                ratio < 1f -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            PlayerRotation.PHONE -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            PlayerRotation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            PlayerRotation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
    }

    /** Only until the next video, the setting stays as it is. */
    override fun rotate() {
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        requestedOrientation = if (isLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }

    // endregion

    // region Small window

    override val enterSmallWindow: (() -> Unit)? by lazy {
        { openSmallWindow() }.takeIf { hasSmallWindow }
    }

    private fun openSmallWindow() {
        try {
            enterPictureInPictureMode(createSmallWindowParams())
        } catch (_: IllegalStateException) {
            // Turned off for this app in Android's settings
        }
    }

    private fun createSmallWindowParams(): PictureInPictureParams {
        val state = viewModel.state.value
        // Android refuses anything narrower or wider
        val ratio = (state.ratio ?: (16f / 9)).coerceIn(0.42f, 2.38f)
        return PictureInPictureParams.Builder()
            .setAspectRatio(Rational((ratio * 1000).roundToInt(), 1000))
            .setActions(
                listOfNotNull(
                    createAction(Control.PREVIOUS, R.drawable.ic_video_previous_24dp, MR.strings.player_previous)
                        .takeIf { state.previous != null },
                    if (state.isPlaying) {
                        createAction(Control.TOGGLE, R.drawable.ic_video_pause_24dp, MR.strings.action_pause)
                    } else {
                        createAction(Control.TOGGLE, R.drawable.ic_video_play_24dp, MR.strings.video_play)
                    },
                    createAction(Control.NEXT, R.drawable.ic_video_next_24dp, MR.strings.player_next)
                        .takeIf { state.next != null },
                ),
            )
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setAutoEnterEnabled(preferences.smallWindowOnLeave.get() && state.isPlaying)
                }
            }
            .build()
    }

    private fun createAction(control: Control, icon: Int, label: StringResource): RemoteAction {
        val text = stringResource(label)
        val intent = Intent(ACTION_CONTROL).setPackage(packageName).putExtra(EXTRA_CONTROL, control.ordinal)
        val pending = PendingIntent.getBroadcast(this, control.ordinal, intent, PendingIntent.FLAG_IMMUTABLE)
        return RemoteAction(Icon.createWithResource(this, icon), text, text, pending)
    }

    /** Newer phones do this by themselves, see above. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S &&
            hasSmallWindow &&
            preferences.smallWindowOnLeave.get() &&
            viewModel.state.value.isPlaying
        ) {
            openSmallWindow()
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isSmallWindow.value = isInPictureInPictureMode
        // The small window was closed, not made large again
        if (!isInPictureInPictureMode && lifecycle.currentState == Lifecycle.State.CREATED) finish()
    }

    // endregion

    /** Before the buttons on the screen get them, or the space bar would press one of those. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        return (event.action == KeyEvent.ACTION_DOWN && useKey(event)) || super.dispatchKeyEvent(event)
    }

    /** For keyboards, headsets and remote controls. */
    private fun useKey(event: KeyEvent): Boolean {
        val skip = (preferences.doubleTapSeconds.get().takeIf { it > 0 } ?: 10) * 1000L
        when (event.keyCode) {
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_K, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK ->
                viewModel.togglePlaying()
            KeyEvent.KEYCODE_MEDIA_PLAY -> viewModel.resume()
            KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP -> viewModel.pause()
            KeyEvent.KEYCODE_N, KeyEvent.KEYCODE_MEDIA_NEXT -> viewModel.playNext()
            KeyEvent.KEYCODE_P, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> viewModel.playPrevious()
            KeyEvent.KEYCODE_J, KeyEvent.KEYCODE_MEDIA_REWIND -> viewModel.seekBy(-skip)
            KeyEvent.KEYCODE_L, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> viewModel.seekBy(skip)
            KeyEvent.KEYCODE_M -> viewModel.setMuted(!viewModel.state.value.isMuted)
            else -> return false
        }
        return true
    }
}

/** Opens a chapter where it belongs: an episode in the player, anything with pages in the reader. */
fun chapterIntent(context: Context, mangaId: Long, chapterId: Long, chapterUrl: String): Intent {
    return if (isEpisodeUrl(chapterUrl)) {
        PlayerActivity.newIntent(context, mangaId, chapterId)
    } else {
        ReaderActivity.newIntent(context, mangaId, chapterId)
    }
}
