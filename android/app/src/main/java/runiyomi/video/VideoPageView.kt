package runiyomi.video

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.view.Gravity
import android.view.MotionEvent
import android.view.TextureView
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import androidx.annotation.OptIn
import androidx.core.view.isInvisible
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.util.system.dpToPx
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import kotlin.math.abs
import kotlin.math.min

/**
 * Shows a video as a page. It plays while most of it is on screen and starts without sound.
 * Taps outside the controls are left to the reader, so they turn pages and open the menu as on images.
 *
 * @param fillWidth takes the height the video needs at full width, for continuous reading. Otherwise the
 * video is fitted into the page.
 */
@SuppressLint("ViewConstructor")
@OptIn(UnstableApi::class)
class VideoPageView(
    context: Context,
    private val fillWidth: Boolean,
) : FrameLayout(context), Player.Listener, ViewTreeObserver.OnPreDrawListener {

    /**
     * @param autoPlay whether to start without being asked.
     * @param withSound whether to start with the sound on.
     * @param repeatShort whether clips shorter than a minute start over.
     */
    data class Config(val autoPlay: Boolean, val withSound: Boolean, val repeatShort: Boolean)

    /** Called with true while a finger is on the controls. */
    var onControlsTouched: ((Boolean) -> Unit)? = null
    var onError: ((Throwable) -> Unit)? = null

    /** Shows the video in the player. */
    var onOpen: ((PageVideo, Uri) -> Unit)? = null

    private val texture = TextureView(context)
    private val poster = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_XY }
    private val playButton = createButton { togglePlaying() }
    private val soundButton = createButton { toggleSound() }
    private val openButton = createButton { openInPlayer() }
    private val seekBar = SeekBar(context)

    private var video: PageVideo? = null
    private var uri: Uri? = null
    private var config = Config(autoPlay = true, withSound = false, repeatShort = true)
    private var player: ExoPlayer? = null
    private var ratio = 16f / 9
    private var isSeeking = false
    private var isWindowShown = true
    private val visibleArea = Rect()

    private val isMuted get() = video?.isMuted ?: !config.withSound
    private val shouldPlay get() = !(video?.isPaused ?: !config.autoPlay)

    private val updateProgress = object : Runnable {
        override fun run() {
            showProgress()
            if (player?.isPlaying == true) postDelayed(this, 250)
        }
    }

    init {
        addView(texture, LayoutParams(0, 0, Gravity.CENTER))
        addView(poster, LayoutParams(0, 0, Gravity.CENTER))
        val controls = ControlBar(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.argb(110, 0, 0, 0))
            addView(playButton, LinearLayout.LayoutParams(48.dpToPx, 48.dpToPx))
            addView(seekBar, LinearLayout.LayoutParams(0, 48.dpToPx, 1f))
            addView(soundButton, LinearLayout.LayoutParams(48.dpToPx, 48.dpToPx))
            addView(openButton, LinearLayout.LayoutParams(48.dpToPx, 48.dpToPx))
        }
        addView(controls, LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
        openButton.setImageResource(R.drawable.ic_video_fullscreen_24dp)
        openButton.contentDescription = context.stringResource(MR.strings.player_open)
        seekBar.contentDescription = context.stringResource(MR.strings.video_position)
        seekBar.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    video?.position = progress.toLong()
                    player?.seekTo(progress.toLong())
                }

                override fun onStartTrackingTouch(bar: SeekBar) {
                    isSeeking = true
                }

                override fun onStopTrackingTouch(bar: SeekBar) {
                    isSeeking = false
                }
            },
        )
    }

    fun setVideo(video: PageVideo, uri: Uri, preview: VideoPreview, config: Config) {
        release()
        this.video = video
        this.uri = uri
        this.config = config
        ratio = preview.ratio
        poster.setImageBitmap(preview.frame)
        poster.isInvisible = false
        seekBar.max = 0
        showButtons()
        requestLayout()
        invalidate()
    }

    /** Stops the video and frees everything it uses. */
    fun recycle() {
        release()
        video = null
        uri = null
        poster.setImageBitmap(null)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = if (fillWidth) (width / ratio).toInt() else MeasureSpec.getSize(heightMeasureSpec)
        val shownWidth = min(width, (height * ratio).toInt())
        val shownHeight = min(height, (width / ratio).toInt())
        listOf(texture, poster).forEach {
            it.layoutParams.width = shownWidth
            it.layoutParams.height = shownHeight
        }
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
        )
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnPreDrawListener(this)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(this)
        release()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        isWindowShown = visibility == VISIBLE
        // Nothing is drawn from now on, so the check below wouldn't notice
        if (!isWindowShown) release()
    }

    /** Runs before anything on screen changes, which covers scrolling, turning pages and zooming. */
    override fun onPreDraw(): Boolean {
        if (video == null || !isWindowShown) return true
        val isOnScreen = isShown && getGlobalVisibleRect(visibleArea)
        when {
            !isOnScreen -> if (player != null) post(::releaseIfHidden)
            isMostlyVisible() -> if (player == null) post(::prepareIfVisible) else play(shouldPlay)
            else -> play(false)
        }
        return true
    }

    /** A video taller than the screen counts once it fills half of the screen. */
    private fun isMostlyVisible(): Boolean {
        return visibleArea.height() * 2 >= min(height, rootView.height) &&
            visibleArea.width() * 2 >= min(width, rootView.width)
    }

    private fun releaseIfHidden() {
        if (!isShown || !getGlobalVisibleRect(visibleArea)) release()
    }

    // Phones can only play a few videos at once, so there's no player until it's needed
    private fun prepareIfVisible() {
        val uri = uri ?: return
        if (player != null || !isAttachedToWindow || !isWindowShown || !isShown) return
        if (!getGlobalVisibleRect(visibleArea) || !isMostlyVisible()) return
        player = ExoPlayer.Builder(context).build().apply {
            addListener(this@VideoPageView)
            setVideoTextureView(texture)
            setHandleAudioBecomingNoisy(true)
            setMediaItem(MediaItem.fromUri(uri), video?.position ?: 0L)
            playWhenReady = shouldPlay
            prepare()
        }
        applySound()
    }

    private fun release() {
        removeCallbacks(updateProgress)
        keepScreenOn = false
        val player = player ?: return
        this.player = null
        // At the end, the next time starts from the beginning
        video?.position = if (player.playbackState == Player.STATE_ENDED) 0L else player.currentPosition
        player.removeListener(this)
        player.release()
        poster.isInvisible = false
        showButtons()
    }

    private fun play(isPlaying: Boolean) {
        val player = player ?: return
        if (player.playWhenReady != isPlaying) player.playWhenReady = isPlaying
    }

    private fun togglePlaying() {
        val video = video ?: return
        val player = player
        if (player != null && player.playbackState == Player.STATE_ENDED) {
            player.seekTo(0)
            video.isPaused = false
        } else {
            video.isPaused = shouldPlay
        }
        play(shouldPlay)
        showButtons()
        invalidate()
    }

    private fun toggleSound() {
        val video = video ?: return
        video.isMuted = !isMuted
        applySound()
        showButtons()
    }

    private fun openInPlayer() {
        // The position is only kept once the player here is gone
        release()
        val video = video ?: return
        onOpen?.invoke(video, uri ?: return)
    }

    private fun applySound() {
        val attributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        // A silent video shouldn't stop the music the user is listening to
        player?.setAudioAttributes(attributes, !isMuted)
        player?.volume = if (isMuted) 0f else 1f
    }

    private fun showButtons() {
        val isPlaying = shouldPlay && player?.playbackState != Player.STATE_ENDED
        playButton.setImageResource(if (isPlaying) R.drawable.ic_video_pause_24dp else R.drawable.ic_video_play_24dp)
        playButton.contentDescription =
            context.stringResource(if (isPlaying) MR.strings.action_pause else MR.strings.video_play)
        soundButton.setImageResource(
            if (isMuted) R.drawable.ic_video_sound_off_24dp else R.drawable.ic_video_sound_on_24dp,
        )
        soundButton.contentDescription =
            context.stringResource(if (isMuted) MR.strings.video_sound_on else MR.strings.video_sound_off)
    }

    private fun showProgress() {
        val player = player ?: return
        val duration = player.duration
        if (duration == C.TIME_UNSET || isSeeking) return
        seekBar.max = duration.toInt()
        seekBar.progress = player.currentPosition.toInt()
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        val player = player ?: return
        if (playbackState == Player.STATE_READY) {
            val isShort = player.duration in 1..MAX_REPEATED_MILLIS
            player.repeatMode = if (config.repeatShort && isShort) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        }
        showProgress()
        showButtons()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        keepScreenOn = isPlaying
        removeCallbacks(updateProgress)
        post(updateProgress)
    }

    override fun onRenderedFirstFrame() {
        poster.isInvisible = true
    }

    override fun onVideoSizeChanged(videoSize: VideoSize) {
        if (videoSize.width == 0 || videoSize.height == 0) return
        val exact = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
        if (abs(exact - ratio) < 0.01f) return
        ratio = exact
        requestLayout()
    }

    override fun onPlayerError(error: PlaybackException) {
        release()
        onError?.invoke(error)
    }

    private fun createButton(onClick: () -> Unit) = ImageButton(context).apply {
        setBackgroundColor(Color.TRANSPARENT)
        setOnClickListener { onClick() }
    }

    /** Keeps the reader from also using touches on the controls to turn pages. */
    private inner class ControlBar(context: Context) : LinearLayout(context) {

        init {
            // Also takes the touches between the buttons
            isClickable = true
        }

        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> onControlsTouched?.invoke(true)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> onControlsTouched?.invoke(false)
            }
            return super.dispatchTouchEvent(event)
        }
    }

    private companion object {
        const val MAX_REPEATED_MILLIS = 60_000L
    }
}
