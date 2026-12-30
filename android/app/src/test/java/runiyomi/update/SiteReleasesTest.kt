package runiyomi.update

import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import tachiyomi.data.release.SiteReleases
import java.io.File

class SiteReleasesTest {

    private val site = "https://runiyomi.rubiks.website"
    private val json = Json { ignoreUnknownKeys = true }

    private fun find(list: String, vararg abis: String) =
        json.decodeFromString<SiteReleases>(list).toRelease(site, abis.toList())

    private fun list(version: String = "0.4.0", file: String = "/downloads/a.apk") = """
        {"android": {"version": "$version", "news": "GIF and video.", "notes": ["One", "Two"], "later": 1,
        "files": {"arm64-v8a": "$file", "armeabi-v7a": "/downloads/b.apk"}}, "mac": {}}
    """

    @Test
    fun `offers the file for the phone's processor`() {
        val release = find(list(), "arm64-v8a", "armeabi-v7a")!!
        release.version shouldBe "0.4.0"
        release.downloadLink shouldBe "$site/downloads/a.apk"
        release.info shouldBe "- One\n- Two"
        release.news shouldBe "GIF and video."

        find(list(), "armeabi-v7a")!!.downloadLink shouldBe "$site/downloads/b.apk"
        find(list(), "x86_64", "x86") shouldBe null
    }

    @Test
    fun `never offers a file from anywhere else`() {
        find(list(file = "https://example.com/a.apk"), "arm64-v8a") shouldBe null
        find(list(file = "//example.com/a.apk"), "arm64-v8a") shouldBe null
        find(list(file = "http://runiyomi.rubiks.website/a.apk"), "arm64-v8a") shouldBe null
    }

    @Test
    fun `ignores lists it can't use`() {
        find("{}", "arm64-v8a") shouldBe null
        find(list(version = "newest"), "arm64-v8a") shouldBe null
    }

    @Test
    fun `reads the list on the website`() {
        val list = File("../../website/updates.json").readText()
        val release = find(list, "arm64-v8a")!!
        File("../../website/index.html").exists() shouldBe true
        release.downloadLink.endsWith("-arm64.apk") shouldBe true
        find(list, "armeabi-v7a")!!.downloadLink.endsWith("-arm32.apk") shouldBe true
        release.info.isNotBlank() shouldBe true
    }
}
