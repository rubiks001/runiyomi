package runiyomi.update

import eu.kanade.tachiyomi.BuildConfig
import okhttp3.HttpUrl.Companion.toHttpUrl
import tachiyomi.core.common.preference.Preference
import java.util.UUID

/**
 * The address an update is downloaded from, with what the website needs to count it once: that it is the app asking, a
 * phone or a tablet, and a random mark. The mark is made anew for every version, so two downloads of the same phone
 * can't be told to belong together, and it says nothing about the phone or who uses it.
 */
object CountedDownload {

    fun link(link: String, isTablet: Boolean, mark: Preference<String>): String {
        val kept = mark.get().split(' ')
        val id = kept.getOrNull(1)?.takeIf { kept[0] == link }
            ?: UUID.randomUUID().toString().also { mark.set("$link $it") }
        return link.toHttpUrl().newBuilder()
            .setQueryParameter("via", if (BuildConfig.DEBUG) "test" else "app")
            .setQueryParameter("on", if (isTablet) "tablet" else "phone")
            .setQueryParameter("mark", id)
            .build()
            .toString()
    }
}
