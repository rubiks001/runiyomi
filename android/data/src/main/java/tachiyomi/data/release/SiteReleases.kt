package tachiyomi.data.release

import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import tachiyomi.domain.release.model.Release

/**
 * The list of the newest versions on Runiyomi's website, `updates.json`.
 * It's made from the files the website really offers, so nobody hears of a version they can't get.
 */
@Serializable
data class SiteReleases(val android: SiteRelease? = null) {

    /** @param abis the processor types the phone supports, the best one first. */
    fun toRelease(site: String, abis: List<String>): Release? {
        val release = android ?: return null
        if (!VERSION.matches(release.version)) return null
        val base = site.toHttpUrl()
        val file = abis.firstNotNullOfOrNull { release.files[it] } ?: return null
        val download = base.resolve(file)?.takeIf { it.isFrom(base) } ?: return null
        return Release(
            version = release.version,
            info = release.notes.joinToString("\n") { "- $it" }.ifEmpty { release.news },
            releaseLink = site,
            downloadLink = download.toString(),
            news = release.news,
        )
    }

    // The app only ever installs what comes from its own website
    private fun HttpUrl.isFrom(site: HttpUrl) = isHttps && host == site.host

    companion object {
        private val VERSION = Regex("""\d{1,5}(\.\d{1,5}){1,3}""")
    }
}

/**
 * @param news what's new, in a sentence.
 * @param files the download of each processor type, such as "arm64-v8a".
 */
@Serializable
data class SiteRelease(
    val version: String,
    val news: String = "",
    val notes: List<String> = emptyList(),
    val files: Map<String, String> = emptyMap(),
)
