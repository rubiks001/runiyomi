package runiyomi.player

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.scale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import kotlin.math.max

/**
 * Small pictures of what's at a position, for while the user looks for a scene. Only the last one asked for is made,
 * so a slow phone shows fewer of them instead of falling behind.
 */
class SeekPreviews(private val context: Context, scope: CoroutineScope) {

    private class Request(val uri: Uri, val position: Long, val duration: Long)

    val frame: StateFlow<ImageBitmap?>
        field = MutableStateFlow<ImageBitmap?>(null)

    private val requests = Channel<Request>(Channel.CONFLATED)

    // These are only used by the job below
    private val frames = LruCache<Long, ImageBitmap>(MAX_FRAMES)
    private var retriever: MediaMetadataRetriever? = null
    private var opened: Uri? = null

    init {
        scope.launch(Dispatchers.IO.limitedParallelism(1)) {
            try {
                for (request in requests) frame.value = read(request)
            } finally {
                retriever?.release()
            }
        }
    }

    fun show(uri: Uri, position: Long, duration: Long) {
        requests.trySend(Request(uri, position, duration))
    }

    private fun read(request: Request): ImageBitmap? {
        return try {
            if (opened != request.uri) open(request.uri)
            val step = max(request.duration / MAX_STEPS, MIN_STEP_MILLIS)
            val index = request.position / step
            frames.get(index) ?: retriever?.frameAt(index * step)?.asImageBitmap()?.also { frames.put(index, it) }
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e)
            null
        }
    }

    private fun open(uri: Uri) {
        frame.value = null
        frames.evictAll()
        retriever?.release()
        retriever = null
        // Also when it fails, as it would fail again
        opened = uri
        retriever = MediaMetadataRetriever().also {
            try {
                it.setDataSource(context, uri)
            } catch (e: Exception) {
                it.release()
                throw e
            }
        }
    }

    private fun MediaMetadataRetriever.frameAt(millis: Long): Bitmap? {
        val option = MediaMetadataRetriever.OPTION_CLOSEST_SYNC
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            return getScaledFrameAtTime(millis * 1000, option, SIZE, SIZE)
        }
        val frame = getFrameAtTime(millis * 1000, option) ?: return null
        val scale = SIZE.toFloat() / max(frame.width, frame.height)
        return frame.scale(max(1, (frame.width * scale).toInt()), max(1, (frame.height * scale).toInt()))
    }

    private companion object {
        const val SIZE = 320
        const val MAX_FRAMES = 50
        const val MAX_STEPS = 300
        const val MIN_STEP_MILLIS = 1000L
    }
}
