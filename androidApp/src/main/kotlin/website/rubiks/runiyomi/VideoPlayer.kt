@file:OptIn(UnstableApi::class)

package website.rubiks.runiyomi

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import okio.BufferedSource
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.buffer
import website.rubiks.runiyomi.app.VideoRequest
import java.io.EOFException

@Composable
fun VideoPlayer(video: VideoRequest, modifier: Modifier) {
    val context = LocalContext.current
    val current by rememberUpdatedState(video)
    val player = remember(video.files, video.path) {
        // Files on the phone are read directly. Only videos inside a ZIP need the slower route.
        val builder = ExoPlayer.Builder(context)
        if (video.files !== FileSystem.SYSTEM) builder.setMediaSourceFactory(DefaultMediaSourceFactory(DataSource.Factory { ZipSource(video.files) }))
        builder.build().apply {
            val uri = if (video.files === FileSystem.SYSTEM) Uri.fromFile(video.path.toFile()) else Uri.Builder().scheme("zip").path(video.path.toString()).build()
            setMediaItem(MediaItem.fromUri(uri), video.startAtSeconds * 1000L)
            repeatMode = if (video.episode) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE
            playWhenReady = true
            addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) = current.onError()
                override fun onVideoSizeChanged(size: VideoSize) {
                    if (size.width > 0 && size.height > 0) current.onShape(size.width * size.pixelWidthHeightRatio / size.height)
                }
            })
            prepare()
        }
    }
    LaunchedEffect(player, video.sound) {
        player.volume = if (video.sound) 1f else 0f
        // A silent video must not stop music playing in another app.
        val movie = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()
        player.setAudioAttributes(movie, video.sound)
    }
    fun report() {
        val length = player.duration
        if (length != C.TIME_UNSET && length > 0) current.onPosition((player.currentPosition / 1000).toInt(), (length / 1000).toInt())
    }
    if (video.episode) LaunchedEffect(player) {
        while (true) {
            delay(5_000)
            report()
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(player, lifecycle) {
        var resume = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                resume = player.playWhenReady
                if (video.episode) report()
                player.pause()
            } else if (event == Lifecycle.Event.ON_START && resume) {
                player.play()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (video.episode) report()
            player.release()
        }
    }
    AndroidView(
        { PlayerView(it).apply { useController = video.episode; keepScreenOn = video.episode } },
        modifier, onRelease = { it.player = null },
    ) { it.player = player }
}

/** Plays a video straight out of an archive. Jumping ahead means reading up to that point, so it is slower. */
internal class ZipSource(private val files: FileSystem) : BaseDataSource(false) {
    private var opened: Uri? = null
    private var source: BufferedSource? = null
    private var remaining = 0L

    override fun open(spec: DataSpec): Long {
        transferInitializing(spec)
        val path = spec.uri.path!!.toPath()
        val size = files.metadata(path).size ?: throw EOFException("$path has no size")
        val input = files.source(path).buffer().also { source = it }
        input.skip(spec.position)
        remaining = if (spec.length == C.LENGTH_UNSET.toLong()) size - spec.position else spec.length
        opened = spec.uri
        transferStarted(spec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val count = source!!.read(buffer, offset, minOf(length.toLong(), remaining).toInt())
        if (count == -1) throw EOFException()
        remaining -= count
        bytesTransferred(count)
        return count
    }

    override fun getUri() = opened

    override fun close() {
        source?.close()
        source = null
        if (opened != null) {
            opened = null
            transferEnded()
        }
    }
}
