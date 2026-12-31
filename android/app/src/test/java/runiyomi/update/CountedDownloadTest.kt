package runiyomi.update

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore

class CountedDownloadTest {

    private val mark = InMemoryPreferenceStore().getString("mark", "")
    private val first = "https://runiyomi.rubiks.website/downloads/runiyomi-0.13.0-arm64.apk"
    private val next = "https://runiyomi.rubiks.website/downloads/runiyomi-0.14.0-arm64.apk"

    private fun link(link: String, isTablet: Boolean = false) =
        CountedDownload.link(link, isTablet, mark).toHttpUrl()

    @Test
    fun `asks for the same file and tells a phone from a tablet`() {
        val phone = link(first)
        phone.newBuilder().query(null).build().toString() shouldBe first
        phone.queryParameter("on") shouldBe "phone"
        link(first, isTablet = true).queryParameter("on") shouldBe "tablet"
        phone.queryParameterNames shouldBe setOf("via", "on", "mark")
    }

    @Test
    fun `trying again counts as the same download, a newer version does not`() {
        val once = link(first).queryParameter("mark")
        link(first).queryParameter("mark") shouldBe once
        link(next).queryParameter("mark") shouldNotBe once
        link(next).queryParameter("mark")!!.length shouldBe 36
    }
}
