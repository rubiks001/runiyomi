package runiyomi.video

import android.net.Uri

/**
 * The video a page shows instead of an image.
 *
 * @param open finds the file to play. It may have to be unpacked first, so never call it on the main thread.
 */
class PageVideo(val open: () -> Uri) {

    /** Kept while the reader is open, so that scrolling back continues where the video was. */
    var position = 0L

    /** Null until the user touches the sound button. */
    var isMuted: Boolean? = null

    /** Set when the user pauses it, so that scrolling doesn't start it again. */
    var isPaused: Boolean? = null

    /** Read once, as it takes a moment. */
    var preview: VideoPreview? = null
}
