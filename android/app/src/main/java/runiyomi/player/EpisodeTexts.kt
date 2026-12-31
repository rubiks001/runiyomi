package runiyomi.player

import androidx.compose.runtime.Composable
import tachiyomi.core.common.util.system.VideoUtil
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.source.local.io.LocalMangaUrl

/** Only local chapters have urls like this. */
internal fun isEpisodeUrl(chapterUrl: String) =
    VideoUtil.isVideo(chapterUrl) && LocalMangaUrl.splitChapter(chapterUrl) != null

val Chapter.isEpisode: Boolean get() = isEpisodeUrl(url)

/** How far the user got: the page, or the time in an episode. */
@Composable
fun chapterProgress(chapterUrl: String, lastPageRead: Int): String {
    return if (isEpisodeUrl(chapterUrl)) {
        formatTime(lastPageRead.toLong())
    } else {
        stringResource(MR.strings.chapter_progress, lastPageRead + 1)
    }
}
