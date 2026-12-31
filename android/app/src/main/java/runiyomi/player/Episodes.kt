package runiyomi.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.util.lang.compareToCaseInsensitiveNaturalOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import tachiyomi.core.common.util.system.VideoUtil
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.source.local.io.LocalFile
import tachiyomi.source.local.io.LocalMangaUrl
import tachiyomi.source.local.io.LocalSourceFileSystem
import java.util.Locale

/** A subtitle file next to a video. */
class SubtitleFile(val uri: Uri, val mimeType: String, val language: String?, val label: String)

/**
 * A video to watch. It's a chapter of its own, or one of the videos in the folder that is the chapter, such as a season.
 *
 * @param index which of the chapter's videos this is.
 * @param count how many videos the chapter has.
 */
class Episode(
    val chapterId: Long,
    val chapterUrl: String,
    val name: String,
    val fileName: String,
    val uri: Uri,
    val subtitles: List<SubtitleFile>,
    val index: Int = 0,
    val count: Int = 1,
) {
    val key = "$chapterId/$fileName"
    val isWholeChapter get() = count == 1 && chapterUrl.endsWith("/$fileName")
    val isLastOfChapter get() = index == count - 1
}

/** Finds the videos of a local series. */
@Inject
class Episodes(private val fileSystem: LocalSourceFileSystem) {

    /** The videos of one chapter. Empty if it has pages to read. */
    suspend fun ofChapter(chapter: Chapter): List<Episode> = withContext(Dispatchers.IO) {
        val (mangaUrl, _) = LocalMangaUrl.splitChapter(chapter.url) ?: return@withContext emptyList()
        val folder = fileSystem.getMangaDirectory(mangaUrl) ?: return@withContext emptyList()
        read(chapter, fileSystem.list(folder))
    }

    /** The videos of all [chapters], in the same order. */
    suspend fun ofAll(mangaUrl: String, chapters: List<Chapter>): List<Episode> = withContext(Dispatchers.IO) {
        val folder: UniFile = fileSystem.getMangaDirectory(mangaUrl) ?: return@withContext emptyList()
        val files = fileSystem.list(folder)
        // Looking into every folder takes a moment, so a few at once
        val readers = Dispatchers.IO.limitedParallelism(4)
        chapters.map { async(readers) { read(it, files) } }.awaitAll().flatten()
    }

    private fun read(chapter: Chapter, mangaFiles: List<LocalFile>): List<Episode> {
        val (_, name) = LocalMangaUrl.splitChapter(chapter.url) ?: return emptyList()
        val file = mangaFiles.find { it.name == name } ?: return emptyList()
        if (!file.isDirectory) {
            if (!VideoUtil.isVideo(name)) return emptyList()
            return listOf(
                Episode(
                    chapterId = chapter.id,
                    chapterUrl = chapter.url,
                    name = chapter.name,
                    fileName = name,
                    uri = file.uri,
                    subtitles = findSubtitles(name, mangaFiles),
                ),
            )
        }
        val inside = file.file?.let(fileSystem::list).orEmpty()
        val videos = getVideosToWatch(inside) { it.name }
        return videos.mapIndexed { index, video ->
            Episode(
                chapterId = chapter.id,
                chapterUrl = chapter.url,
                name = "${chapter.name} · ${video.nameWithoutExtension}",
                fileName = video.name,
                uri = video.uri,
                subtitles = findSubtitles(video.name, inside),
                index = index,
                count = videos.size,
            )
        }
    }

    private fun findSubtitles(video: String, files: List<LocalFile>): List<SubtitleFile> {
        return files.filter { !it.isDirectory }.mapNotNull { file ->
            val (mimeType, tag) = matchSubtitle(video, file.name) ?: return@mapNotNull null
            SubtitleFile(file.uri, mimeType, language = tag.takeIf(::isLanguage), label = tag.ifEmpty { file.name })
        }
    }
}

private val pictureTypes = setOf("jpg", "jpeg", "png", "webp", "gif", "avif", "heif", "heic", "jxl", "bmp")
private val coverNames = setOf("cover", "poster", "folder", "thumb", "thumbnail", "fanart", "banner")

/** The videos of a folder in order, or none if it has pages too, as the videos are part of those then. */
internal fun <T> getVideosToWatch(files: List<T>, getName: (T) -> String): List<T> {
    val shown = files.filterNot { getName(it).startsWith('.') }
    val hasPages = shown.any { file ->
        val name = getName(file).lowercase()
        name.substringAfterLast('.', "") in pictureTypes && name.substringBeforeLast('.') !in coverNames
    }
    if (hasPages) return emptyList()
    return shown.filter { VideoUtil.isVideo(getName(it)) }
        .sortedWith { a, b -> getName(a).compareToCaseInsensitiveNaturalOrder(getName(b)) }
}

/**
 * Whether [file] holds subtitles for [video], which has to start with the same name: "Episode 1.srt" and
 * "Episode 1.en.srt" belong to "Episode 1.mkv".
 *
 * @return the type of subtitles, and what comes after the name, often a language.
 */
@OptIn(UnstableApi::class)
internal fun matchSubtitle(video: String, file: String): Pair<String, String>? {
    val mimeType = when (file.substringAfterLast('.', "").lowercase()) {
        "srt" -> MimeTypes.APPLICATION_SUBRIP
        "vtt" -> MimeTypes.TEXT_VTT
        "ass", "ssa" -> MimeTypes.TEXT_SSA
        "ttml", "dfxp" -> MimeTypes.APPLICATION_TTML
        else -> return null
    }
    val name = video.substringBeforeLast('.')
    val rest = file.substringBeforeLast('.')
    if (!rest.startsWith(name, ignoreCase = true)) return null
    val tag = rest.substring(name.length)
    // "Episode 10.srt" isn't for "Episode 1.mkv"
    if (tag.isNotEmpty() && tag.first() !in "._- [(") return null
    return mimeType to tag.trim('.', '_', '-', ' ', '[', ']', '(', ')')
}

private val languages by lazy { Locale.getISOLanguages().toSet() }

internal fun isLanguage(tag: String): Boolean {
    val language = tag.substringBefore('-').substringBefore('_').lowercase()
    return language in languages || languages.any { Locale.forLanguageTag(it).isO3Language == language }
}
