package tachiyomi.source.local.io

import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.core.common.util.system.VideoUtil

/**
 * What is in a manga's folder, counting everything in its chapters too.
 *
 * @param hasEpisodes whether there are videos to watch, not only videos between the pages of a chapter.
 */
data class LocalContents(
    val size: Long,
    val hasFolders: Boolean,
    val hasArchives: Boolean,
    val hasVideos: Boolean,
    val hasEpisodes: Boolean,
    val hasLoosePages: Boolean,
) {
    companion object {

        /**
         * Looks through the whole manga. Its chapters are remembered in [index] until their folder changes, so
         * only the first time takes long.
         */
        fun read(all: List<LocalFile>, index: LocalFolderIndex, list: (LocalFile) -> List<LocalFile>): LocalContents {
            val files = all.filterNot { it.isHidden }
            val (folders, others) = files.partition { it.isDirectory }
            val chapters = folders.map { readChapter(it, index, list) }
            val hasImages = others.any { !it.isCover && it.isImage }
            val hasLooseVideos = others.any { VideoUtil.isVideo(it.name) }
            return LocalContents(
                size = others.sumOf { it.size } + chapters.sumOf { it.size },
                hasFolders = folders.isNotEmpty(),
                hasArchives = others.any { Archive.isSupported(it) || it.extension.equals("epub", ignoreCase = true) },
                hasVideos = hasLooseVideos || chapters.any { it.hasVideos },
                hasEpisodes = (hasLooseVideos && !hasImages) || chapters.any { it.hasEpisodes },
                hasLoosePages = hasImages,
            )
        }

        /** How large the folder of one chapter is, with everything in it. */
        fun sizeOf(folder: LocalFile, index: LocalFolderIndex, list: (LocalFile) -> List<LocalFile>): Long =
            readChapter(folder, index, list).size

        private fun readChapter(folder: LocalFile, index: LocalFolderIndex, list: (LocalFile) -> List<LocalFile>) =
            index.get(folder.uri.toString(), folder.lastModified) { Chapter.read(folder, list).save() }
                .let(Chapter::restore)

        private val LocalFile.isCover get() = nameWithoutExtension.equals("cover", ignoreCase = true)

        // By the name alone, as opening every file would take far too long
        private val LocalFile.isImage get() = ImageUtil.isImage(name.lowercase().replace(".jpeg", ".jpg"))
    }

    private class Chapter(val size: Long, val hasVideos: Boolean, val hasEpisodes: Boolean) {

        fun save() = "$size $hasVideos $hasEpisodes"

        companion object {
            fun restore(saved: String?): Chapter {
                val parts = saved?.split(' ').orEmpty()
                return Chapter(
                    size = parts.getOrNull(0)?.toLongOrNull() ?: 0,
                    hasVideos = parts.getOrNull(1) == "true",
                    hasEpisodes = parts.getOrNull(2) == "true",
                )
            }

            fun read(folder: LocalFile, list: (LocalFile) -> List<LocalFile>): Chapter {
                val (folders, files) = list(folder).partition { it.isDirectory }
                val inside = folders.map { read(it, list) }
                val hasVideos = files.any { VideoUtil.isVideo(it.name) }
                return Chapter(
                    size = files.sumOf { it.size } + inside.sumOf { it.size },
                    hasVideos = hasVideos || inside.any { it.hasVideos },
                    hasEpisodes = hasVideos && !hasPages(files.map { it.name }),
                )
            }
        }
    }
}
