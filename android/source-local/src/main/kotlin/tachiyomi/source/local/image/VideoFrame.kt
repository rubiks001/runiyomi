package tachiyomi.source.local.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.core.graphics.scale
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import kotlin.math.max

/**
 * A picture from the start of a video to recognize it by.
 *
 * @param image null if the phone can't read this kind of video.
 * @param seconds how long the video is, or 0 if that isn't known.
 */
class VideoFrame(val image: Bitmap?, val seconds: Long) {

    companion object {

        /** @param size how long the longer side is at most. Null for as large as the video. */
        fun read(context: Context, uri: Uri, size: Int? = null): VideoFrame {
            val retriever = MediaMetadataRetriever()
            return try {
                retriever.setDataSource(context, uri)
                val length = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                // Videos often start in black, so later moments are tried until there's something to see
                val frame = listOf(1_000L, length / 10, length / 4, length / 2)
                    .distinct()
                    .firstNotNullOfOrNull { moment -> retriever.frameAt(moment, size)?.takeUnless { it.isNearlyBlack() } }
                    ?: retriever.frameAt(1_000L, size)
                VideoFrame(frame, length / 1000)
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "No picture from $uri" }
                VideoFrame(null, 0)
            } finally {
                retriever.release()
            }
        }

        private fun MediaMetadataRetriever.frameAt(millis: Long, size: Int?): Bitmap? {
            val option = MediaMetadataRetriever.OPTION_CLOSEST_SYNC
            if (size != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                return getScaledFrameAtTime(millis * 1000, option, size, size)
            }
            val frame = getFrameAtTime(millis * 1000, option) ?: return null
            val scale = (size ?: return frame).toFloat() / max(frame.width, frame.height)
            if (scale >= 1) return frame
            return frame.scale(max(1, (frame.width * scale).toInt()), max(1, (frame.height * scale).toInt()))
        }

        private fun Bitmap.isNearlyBlack(): Boolean {
            val small = scale(16, 16)
            val brightness = (0 until 256).sumOf { i ->
                val color = small.getPixel(i % 16, i / 16)
                maxOf(Color.red(color), Color.green(color), Color.blue(color))
            } / 256
            return brightness < 24
        }
    }
}
