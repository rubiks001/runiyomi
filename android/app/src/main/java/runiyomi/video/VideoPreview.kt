package runiyomi.video

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import kotlin.math.max

/**
 * What to show before a video plays.
 *
 * @param ratio the width divided by the height. Knowing it beforehand keeps the pages below from jumping.
 */
class VideoPreview(val ratio: Float, val frame: Bitmap?) {

    companion object {
        private const val DEFAULT_RATIO = 16f / 9
        private const val MAX_SIZE = 1280

        /** Never fails, as the player may still be able to play what this can't read. */
        fun read(context: Context, uri: Uri): VideoPreview {
            val retriever = MediaMetadataRetriever()
            return try {
                retriever.setDataSource(context, uri)
                val ratio = videoRatio(
                    width = retriever.number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH),
                    height = retriever.number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT),
                    rotation = retriever.number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION),
                )
                VideoPreview(ratio ?: DEFAULT_RATIO, retriever.firstFrame(ratio ?: DEFAULT_RATIO))
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e)
                VideoPreview(DEFAULT_RATIO, null)
            } finally {
                retriever.release()
            }
        }

        private fun MediaMetadataRetriever.number(key: Int) = extractMetadata(key)?.toIntOrNull() ?: 0

        private fun MediaMetadataRetriever.firstFrame(ratio: Float): Bitmap? {
            val option = MediaMetadataRetriever.OPTION_CLOSEST_SYNC
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return getFrameAtTime(0, option)
            val width = if (ratio >= 1) MAX_SIZE else (MAX_SIZE * ratio).toInt()
            val height = if (ratio >= 1) (MAX_SIZE / ratio).toInt() else MAX_SIZE
            return getScaledFrameAtTime(0, option, max(1, width), max(1, height))
        }
    }
}

/** Phones record upright videos lying on their side, with the rotation next to it. Null if the size isn't known. */
internal fun videoRatio(width: Int, height: Int, rotation: Int): Float? {
    if (width <= 0 || height <= 0) return null
    return if (rotation % 180 == 0) width.toFloat() / height else height.toFloat() / width
}
