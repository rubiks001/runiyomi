package runiyomi.network

import android.webkit.CookieManager
import eu.kanade.tachiyomi.network.AndroidCookieJar
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.jupiter.api.Test

/** Old phones often have no working WebView, and Android keeps the cookies in there. */
class CookieJarTest {

    private val url = "https://manga.example/list".toHttpUrl()

    private fun cookie(text: String) = Cookie.parse(url, text)!!

    private fun AndroidCookieJar.said() = loadForRequest(url).map { "${it.name}=${it.value}" }

    private val broken = AndroidCookieJar { throw RuntimeException("No WebView installed") }

    @Test
    fun `without a WebView, cookies are still sent back`() {
        broken.loadForRequest(url).shouldBeEmpty()
        broken.saveFromResponse(url, listOf(cookie("a=1"), cookie("b=2")))
        broken.saveFromResponse(url, listOf(cookie("a=3")))
        broken.said().sorted() shouldContainExactly listOf("a=3", "b=2")
    }

    @Test
    fun `without a WebView, other websites and old cookies are left out`() {
        broken.saveFromResponse(url, listOf(cookie("a=1"), cookie("gone=1; Max-Age=0"), cookie("deep=1; Path=/other")))
        broken.loadForRequest("https://other.example/".toHttpUrl()).shouldBeEmpty()
        broken.said() shouldContainExactly listOf("a=1")
    }

    @Test
    fun `without a WebView, cookies can be removed`() {
        broken.saveFromResponse(url, listOf(cookie("a=1"), cookie("b=2")))
        broken.remove(url, listOf("a")) shouldBe 1
        broken.said() shouldContainExactly listOf("b=2")
        broken.removeAll()
        broken.said().shouldBeEmpty()
    }

    @Test
    fun `Android's own are used as soon as they are there, as while it updates they aren't`() {
        val manager = mockk<CookieManager>(relaxed = true) { every { getCookie(any()) } returns "x=9" }
        var isThere = false
        val jar = AndroidCookieJar { if (isThere) manager else throw RuntimeException("Updating") }
        jar.saveFromResponse(url, listOf(cookie("a=1")))
        isThere = true
        jar.said() shouldContainExactly listOf("x=9")
        jar.saveFromResponse(url, listOf(cookie("c=1")))
        verify { manager.setCookie(url.toString(), match<String> { it.startsWith("c=1") }) }
    }
}
