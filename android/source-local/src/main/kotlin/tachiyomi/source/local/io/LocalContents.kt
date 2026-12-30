package tachiyomi.source.local.io

import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.core.common.util.system.VideoUtil

/** What is in a manga's folder, counting everything in its chapters too. */
data class LocalContents(
    val size: Long,
    val hasFolders: Boolean,
    val hasArchives: Boolean,
    val hasVideos: Boolean,
    val hasLoosePages: Boolean,
) {
    companion object {

        /**
         * Looks through the whole manga. Its chapters are remembered in [index] until their folder changes, so
         * only the first time takes long.
         */
        fun read(manga: LocalFile, index: LocalFolderIndex, list: (LocalFile) -> List<LocalFile>): LocalContents {
            val files = list(manga).filterNot { it.isHidden }
            val (folders, others) = files.partition { it.isDirectory }
            val chapters = folders.map { folder ->
                index.get(folder.uri.toString(), folder.lastModified) { Chapter.read(folder, list).save() }
                    .let(Chapter::restore)
            }
            val hasImages = others.any { !it.isCover && it.isImage }
            return LocalContents(
                size = others.sumOf { it.size } + chapters.sumOf { it.size },
                hasFolders = folders.isNotEmpty(),
                hasArchives = others.any { Archive.isSupported(it) || it.extension.equals("epub", ignoreCase = true) },
                hasVideos = others.any { VideoUtil.isVideo(it.name) } || chapters.any { it.hasVideos },
                hasLoosePages = hasImages,
            )
        }

        private val LocalFile.isCover get() = nameWithoutExtension.equals("cover", ignoreCase = true)

        // By the name alone, as opening every file would take far too long
        private val LocalFile.isImage get() = ImageUtil.isImage(name.lowercase().replace(".jpeg", ".jpg"))
    }

    private class Chapter(val size: Long, val hasVideos: Boolean) {

        fun save() = "$size $hasVideos"

        companion object {
            fun restore(saved: String?): Chapter {
                val size = saved?.substringBefore(' ')?.toLongOrNull() ?: 0
                return Chapter(size, saved?.endsWith(" true") == true)
            }

            fun read(folder: LocalFile, list: (LocalFile) -> List<LocalFile>): Chapter {
                val (folders, files) = list(folder).partition { it.isDirectory }
                val inside = folders.map { read(it, list) }
                return Chapter(
                    size = files.sumOf { it.size } + inside.sumOf { it.size },
                    hasVideos = files.any { VideoUtil.isVideo(it.name) } || inside.any { it.hasVideos },
                )
            }
        }
    }
}
