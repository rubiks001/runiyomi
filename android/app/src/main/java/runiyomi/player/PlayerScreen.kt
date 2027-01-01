package runiyomi.player

import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import kotlinx.coroutines.delay
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Brightness6
import mihon.icons.materialsymbols.rounded.FastForward
import mihon.icons.materialsymbols.rounded.FastRewind
import mihon.icons.materialsymbols.rounded.LockOpen
import mihon.icons.materialsymbols.rounded.VolumeOff
import mihon.icons.materialsymbols.rounded.VolumeUp
import runiyomi.brand.CubeAnimation
import runiyomi.brand.CubeScene
import runiyomi.trash.UndoMessages
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

/** What the player needs from the window it's in. */
interface PlayerWindow {
    /** From 0 to 1. */
    var brightness: Float

    /** From 0 to 1. */
    var volume: Float

    /** Null if the phone has no small windows. */
    val enterSmallWindow: (() -> Unit)?

    fun showBars(isShown: Boolean)
    fun rotate()
    fun close()
}

private enum class Sheet { EPISODES, TRACKS, SPEED, OPTIONS, DETAILS }

private class Level(val action: SwipeAction, val value: Float, val side: Side)

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(viewModel: PlayerViewModel, window: PlayerWindow, isSmallWindow: Boolean) {
    // The time runs from left to right in every language, and the gestures follow the buttons
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize().background(Color.Black).clipToBounds()) {
            val state by viewModel.state.collectAsState()
            var areControlsShown by remember { mutableStateOf(true) }
            VideoPicture(viewModel, state, areControlsShown && !isSmallWindow)
            if (!isSmallWindow) {
                PlayerOverlay(viewModel, window, state, areControlsShown) { areControlsShown = it }
            }
        }
    }
}

/** The video itself with its subtitles. */
@OptIn(UnstableApi::class)
@Composable
private fun BoxWithConstraintsScope.VideoPicture(
    viewModel: PlayerViewModel,
    state: PlayerViewModel.State,
    areControlsShown: Boolean,
) {
    val fit by viewModel.preferences.fit.collectAsState()
    val size = getPictureSize(maxWidth.value, maxHeight.value, state.ratio ?: DEFAULT_RATIO, fit)
        .let { (width, height) -> DpSize(width.dp, height.dp) }

    val view = LocalView.current
    DisposableEffect(state.isPlaying) {
        view.keepScreenOn = state.isPlaying
        onDispose { view.keepScreenOn = false }
    }

    AndroidView(
        factory = { context -> SurfaceView(context).also(viewModel.player::setVideoSurfaceView) },
        onRelease = viewModel.player::clearVideoSurfaceView,
        modifier = Modifier.align(Alignment.Center).requiredSize(size),
    )

    val context = LocalContext.current
    val subtitles = remember { SubtitleView(context) }
    DisposableEffect(viewModel) {
        val listener = object : Player.Listener {
            override fun onCues(cueGroup: CueGroup) = subtitles.setCues(cueGroup.cues)
        }
        subtitles.setCues(viewModel.player.currentCues.cues)
        viewModel.player.addListener(listener)
        onDispose { viewModel.player.removeListener(listener) }
    }
    val subtitleSize by viewModel.preferences.subtitleSize.collectAsState()
    val hasBackground by viewModel.preferences.subtitleBackground.collectAsState()
    val shownHeight = min(size.height, maxHeight)
    // Out of the way of the position bar if the video reaches down there
    val gap = (maxHeight - shownHeight) / 2
    val raise by animateDpAsState(if (areControlsShown && gap < CONTROLS_HEIGHT) CONTROLS_HEIGHT - gap else 0.dp)
    // Goes by the shorter side, so that turning the phone doesn't change the size
    val textSize = min(maxWidth, maxHeight).value * SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * subtitleSize / 100
    AndroidView(
        factory = { subtitles },
        update = {
            it.setFixedTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, textSize)
            it.setStyle(
                CaptionStyleCompat(
                    android.graphics.Color.WHITE,
                    if (hasBackground) SUBTITLE_BACKGROUND else android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT,
                    CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                    android.graphics.Color.BLACK,
                    null,
                ),
            )
        },
        modifier = Modifier
            .align(Alignment.Center)
            .size(min(size.width, maxWidth), shownHeight)
            .offset(y = -raise),
    )
}

/** Everything over the video: the gestures, the buttons and the messages. */
@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BoxWithConstraintsScope.PlayerOverlay(
    viewModel: PlayerViewModel,
    window: PlayerWindow,
    state: PlayerViewModel.State,
    areControlsShown: Boolean,
    onShowControls: (Boolean) -> Unit,
) {
    val preferences = viewModel.preferences
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val position by viewModel.position.collectAsState()

    var isLocked by remember { mutableStateOf(false) }
    var isUnlockShown by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    // Starts the time until the controls hide again
    var touches by remember { mutableIntStateOf(0) }

    var seekStart by remember { mutableStateOf<Long?>(null) }
    var seekTarget by remember { mutableStateOf<Long?>(null) }
    val previews = remember { SeekPreviews(context.applicationContext, scope) }
    val previewFrame by previews.frame.collectAsState()

    var level by remember { mutableStateOf<Level?>(null) }
    var skipped by remember { mutableStateOf<Pair<Side, Int>?>(null) }
    var fitMessage by remember { mutableStateOf<PictureFit?>(null) }

    fun lookAt(target: Long) {
        val duration = viewModel.state.value.duration
        val uri = viewModel.state.value.current?.uri ?: return
        if (duration <= 0) return
        if (seekStart == null) seekStart = viewModel.position.value
        val valid = target.coerceIn(0, duration)
        seekTarget = valid
        previews.show(uri, valid, duration)
    }

    fun endLook(isCancelled: Boolean = false) {
        val target = seekTarget
        seekStart = null
        seekTarget = null
        touches++
        if (target != null && !isCancelled) viewModel.seekTo(target)
    }

    fun changeFit(fit: PictureFit) {
        preferences.fit.set(fit)
        fitMessage = fit
    }

    val hideAfter by preferences.hideControlsAfter.collectAsState()
    val isKept = !state.isPlaying || state.isEnded || state.hasFailed || sheet != null || seekTarget != null || hideAfter == 0
    LaunchedEffect(areControlsShown, isKept, touches, hideAfter) {
        if (!areControlsShown || isKept) return@LaunchedEffect
        delay(hideAfter * 1000L)
        onShowControls(false)
    }
    LaunchedEffect(areControlsShown, isLocked) { window.showBars(areControlsShown && !isLocked) }
    LaunchedEffect(level) {
        if (level == null) return@LaunchedEffect
        delay(800)
        level = null
    }
    LaunchedEffect(skipped) {
        if (skipped == null) return@LaunchedEffect
        delay(800)
        skipped = null
    }
    LaunchedEffect(fitMessage) {
        if (fitMessage == null) return@LaunchedEffect
        delay(1000)
        fitMessage = null
    }
    LaunchedEffect(isUnlockShown, touches) {
        if (!isUnlockShown) return@LaunchedEffect
        delay(3000)
        isUnlockShown = false
    }

    BackHandler(enabled = isLocked) {
        isUnlockShown = true
        touches++
    }

    val currentShown by rememberUpdatedState(areControlsShown)
    val gestures = remember(viewModel, window) {
        object : PlayerGestureListener {
            private var value = 0f
            private var isSwiping = false

            override fun onTap() {
                onShowControls(!currentShown)
                touches++
            }

            override fun canDoubleTap(side: Side) =
                if (side == Side.CENTER) preferences.doubleTapPauses.get() else preferences.doubleTapSeconds.get() > 0

            override fun onDoubleTap(side: Side) {
                if (side == Side.CENTER) return viewModel.togglePlaying()
                val seconds = preferences.doubleTapSeconds.get() * if (side == Side.LEFT) -1 else 1
                skipped = side to (skipped?.takeIf { it.first == side }?.second ?: 0) + seconds
                viewModel.seekBy(seconds * 1000L)
            }

            private fun actionOf(side: Side) =
                (if (side == Side.LEFT) preferences.leftSwipe else preferences.rightSwipe).get()

            override fun canSwipe(side: Side) = actionOf(side) != SwipeAction.NOTHING

            override fun onSwipe(side: Side, amount: Float) {
                val action = actionOf(side)
                val isVolume = action == SwipeAction.VOLUME
                if (!isSwiping) {
                    isSwiping = true
                    value = when {
                        !isVolume -> window.brightness
                        // Otherwise a silent video would jump to full volume
                        viewModel.state.value.isMuted -> 0f
                        else -> window.volume
                    }
                }
                value = (value + amount * SWIPE_FACTOR).coerceIn(0f, 1f)
                if (isVolume) {
                    window.volume = value
                    viewModel.setMuted(value == 0f)
                } else {
                    window.brightness = value
                }
                level = Level(action, value, side)
            }

            override fun canSeek() = preferences.swipeToSeek.get() && viewModel.state.value.duration > 0

            override fun onSeek(amount: Float) {
                lookAt((seekStart ?: viewModel.position.value) + (amount * SWIPE_SEEK_MILLIS).toLong())
            }

            override fun onDragEnd(isCancelled: Boolean) {
                isSwiping = false
                if (seekTarget != null) endLook(isCancelled)
            }

            override fun onHold(): Boolean {
                if (preferences.holdSpeed.get() == 0 || !viewModel.state.value.isPlaying) return false
                viewModel.holdSpeed(true)
                return true
            }

            override fun onHoldEnd() = viewModel.holdSpeed(false)

            override fun onPinch(isOpening: Boolean) {
                if (preferences.pinchToFill.get()) changeFit(if (isOpening) PictureFit.FILL else PictureFit.FIT)
            }
        }
    }

    if (areControlsShown && !isLocked) ControlsShade()

    if (isLocked) {
        Box(
            modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                detectTapGestures {
                    isUnlockShown = !isUnlockShown
                    touches++
                }
            },
        )
    } else {
        Box(modifier = Modifier.fillMaxSize().pointerInput(gestures) { detectPlayerGestures(scope, gestures) })
    }

    // Stays the same while the bars come and go, so that nothing jumps
    val insets = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)
    Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(insets)) {
        AnimatedVisibility(visible = areControlsShown && !isLocked, enter = fadeIn(), exit = fadeOut()) {
            val skipIntro by preferences.skipIntro.collectAsState()
            PlayerControls(
                state = state,
                viewModel = viewModel,
                seekTarget = seekTarget,
                position = position,
                skipIntro = skipIntro,
                actions = PlayerActions(
                    onBack = window::close,
                    onLock = {
                        isLocked = true
                        isUnlockShown = true
                        touches++
                        onShowControls(false)
                    },
                    onSmallWindow = window.enterSmallWindow,
                    onRotate = window::rotate,
                    onFit = {
                        val current = preferences.fit.get()
                        changeFit(PictureFit.entries[(current.ordinal + 1) % PictureFit.entries.size])
                        touches++
                    },
                    onEpisodes = { sheet = Sheet.EPISODES },
                    onTracks = { sheet = Sheet.TRACKS },
                    onSpeed = { sheet = Sheet.SPEED },
                    onOptions = { sheet = Sheet.OPTIONS },
                    onDetails = { sheet = Sheet.DETAILS },
                ),
                onSeek = ::lookAt,
                onSeekEnd = ::endLook,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (state.isLoading && !areControlsShown) {
            CubeAnimation(
                scene = CubeScene.VIDEO,
                modifier = Modifier.align(Alignment.Center).height(72.dp).progressSemantics(),
                after = 0.3f,
                isOnDark = true,
            )
        }

        val target = seekTarget
        if (target != null) {
            SeekTarget(target, seekStart ?: target, previewFrame, Modifier.align(Alignment.Center))
        }

        level?.let {
            val isVolume = it.action == SwipeAction.VOLUME
            LevelIndicator(
                icon = when {
                    !isVolume -> MaterialSymbols.Rounded.Brightness6
                    it.value == 0f -> MaterialSymbols.Rounded.VolumeOff
                    else -> MaterialSymbols.Rounded.VolumeUp
                },
                level = it.value,
                // On the other side, where the finger doesn't cover it
                modifier = Modifier
                    .align(if (it.side == Side.LEFT) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(horizontal = 32.dp),
            )
        }

        skipped?.let { (side, seconds) ->
            PlayerPill(
                text = stringResource(MR.strings.player_seconds, (if (seconds > 0) "+" else "") + seconds),
                icon = if (side == Side.LEFT) MaterialSymbols.Rounded.FastRewind else MaterialSymbols.Rounded.FastForward,
                modifier = Modifier
                    .align(if (side == Side.LEFT) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 32.dp),
            )
        }

        Column(
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 64.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.isHoldingSpeed) {
                PlayerPill(formatSpeed(preferences.holdSpeed.get()), MaterialSymbols.Rounded.FastForward)
            }
            fitMessage?.let { PlayerPill(stringResource(it.label), icon = null) }
            SoundHint(state, viewModel)
        }

        if (isLocked && isUnlockShown) {
            PlayerPill(
                text = stringResource(MR.strings.player_unlock),
                icon = MaterialSymbols.Rounded.LockOpen,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp),
                onClick = {
                    isLocked = false
                    isUnlockShown = false
                    onShowControls(true)
                    touches++
                },
            )
        }

        if (state.hasFailed || state.couldNotOpen) {
            Failure(state, viewModel, Modifier.align(Alignment.Center))
        } else if (state.nextIn != null && state.next != null) {
            NextEpisode(state.next, state.nextIn, viewModel, Modifier.align(Alignment.BottomEnd))
        }
    }

    UndoMessages(Modifier.align(Alignment.BottomCenter))

    val onDismiss: () -> Unit = {
        sheet = null
        touches++
    }
    when (sheet) {
        Sheet.EPISODES -> EpisodesSheet(state, onDismiss) {
            onDismiss()
            viewModel.switchTo(it)
        }
        Sheet.TRACKS -> TracksSheet(state, viewModel, onDismiss)
        Sheet.SPEED -> SpeedSheet(state, viewModel, onDismiss)
        Sheet.OPTIONS -> OptionsSheet(state, viewModel, onDismiss)
        Sheet.DETAILS -> VideoSheet(state, viewModel, onDismiss)
        null -> {}
    }
}

/** Videos start silent, which looks like something is broken if nobody says so. */
@Composable
private fun SoundHint(state: PlayerViewModel.State, viewModel: PlayerViewModel) {
    var isShown by remember { mutableStateOf(true) }
    LaunchedEffect(state.isLoading) {
        if (state.isLoading) return@LaunchedEffect
        delay(8000)
        isShown = false
    }
    when {
        !isShown || state.isLoading -> {}
        state.isSoundUnsupported -> PlayerPill(
            stringResource(MR.strings.player_sound_unsupported),
            MaterialSymbols.Rounded.VolumeOff,
        )
        state.isMuted && state.soundTracks.isNotEmpty() -> PlayerPill(
            text = stringResource(MR.strings.video_sound_on),
            icon = MaterialSymbols.Rounded.VolumeUp,
            onClick = { viewModel.setMuted(false) },
        )
    }
}

@Composable
private fun NextEpisode(next: Episode, seconds: Int, viewModel: PlayerViewModel, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .padding(end = 24.dp, bottom = 112.dp)
            .background(Color.Black.copy(alpha = 0.75f), MaterialTheme.shapes.large)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.End,
    ) {
        Text(
            text = stringResource(MR.strings.player_next_in, seconds),
            color = Color.White.copy(alpha = 0.8f),
            style = MaterialTheme.typography.bodySmall,
        )
        Text(text = next.name, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LightButton(stringResource(MR.strings.action_cancel), viewModel::stopCountdown)
            Button(onClick = viewModel::playNext) { Text(stringResource(MR.strings.player_play_now)) }
        }
    }
}

@Composable
private fun Failure(state: PlayerViewModel.State, viewModel: PlayerViewModel, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(if (state.couldNotOpen) MR.strings.chapter_not_found else MR.strings.video_failed),
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LightButton(stringResource(MR.strings.action_retry), viewModel::retry)
            if (state.next != null) {
                Button(onClick = viewModel::playNext) { Text(stringResource(MR.strings.player_next)) }
            }
        }
    }
}

/** The theme's own colour can be too dark to read over a video. */
@Composable
private fun LightButton(text: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.6f)),
    ) {
        Text(text)
    }
}

/** @return the width and height to show the video at, which can be more than the screen has. */
internal fun getPictureSize(width: Float, height: Float, ratio: Float, fit: PictureFit): Pair<Float, Float> {
    val isLimitedByWidth = width / height < ratio
    return when {
        fit == PictureFit.STRETCH -> width to height
        isLimitedByWidth == (fit == PictureFit.FIT) -> width to width / ratio
        else -> height * ratio to height
    }
}

private const val DEFAULT_RATIO = 16f / 9
private const val SWIPE_FACTOR = 1.3f

/** How far a swipe over the whole width goes. */
private const val SWIPE_SEEK_MILLIS = 90_000f
private const val SUBTITLE_BACKGROUND = 0xAA000000.toInt()
private val CONTROLS_HEIGHT = 84.dp
