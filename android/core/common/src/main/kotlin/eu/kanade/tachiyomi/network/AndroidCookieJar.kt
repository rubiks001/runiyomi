package eu.kanade.tachiyomi.network

import android.webkit.CookieManager
import logcat.LogPriority
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import tachiyomi.core.common.util.system.logcat

/**
 * Android's cookies, which the WebView shares. Some phones, old ones above all, have none that works, and none has one
 * while it's being updated. Cookies are then kept here until the app closes, or nothing could be loaded at all.
 */
class AndroidCookieJar(private val find: () -> CookieManager = { CookieManager.getInstance() }) : CookieJar {

    @Volatile
    private var found: CookieManager? = null

    private val manager: CookieManager?
        get() = found ?: try {
            find().also { found = it }
        } catch (e: Throwable) {
            logcat(LogPriority.WARN) { "No WebView to keep cookies in: $e" }
            null
        }

    private val own = mutableListOf<Cookie>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val manager = manager
        if (manager == null) {
            synchronized(own) {
                own.removeAll { old -> cookies.any { it.name == old.name && it.domain == old.domain && it.path == old.path } }
                own += cookies
            }
            return
        }
        val urlString = url.toString()

        cookies.forEach { manager.setCookie(urlString, it.toString()) }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        return get(url)
    }

    fun get(url: HttpUrl): List<Cookie> {
        val manager = manager ?: return synchronized(own) {
            val now = System.currentTimeMillis()
            own.removeAll { it.expiresAt <= now }
            own.filter { it.matches(url) }
        }
        val cookies = manager.getCookie(url.toString())

        return if (cookies != null && cookies.isNotEmpty()) {
            cookies.split(";").mapNotNull { Cookie.parse(url, it) }
        } else {
            emptyList()
        }
    }

    fun remove(url: HttpUrl, cookieNames: List<String>? = null, maxAge: Int = -1): Int {
        val manager = manager ?: return synchronized(own) {
            val gone = own.filter { it.matches(url) && (cookieNames == null || it.name in cookieNames) }
            own.removeAll(gone)
            gone.size
        }
        val urlString = url.toString()
        val cookies = manager.getCookie(urlString) ?: return 0

        fun List<String>.filterNames(): List<String> {
            return if (cookieNames != null) {
                this.filter { it in cookieNames }
            } else {
                this
            }
        }

        return cookies.split(";")
            .map { it.substringBefore("=") }
            .filterNames()
            .onEach { manager.setCookie(urlString, "$it=;Max-Age=$maxAge") }
            .count()
    }

    fun removeAll() {
        synchronized(own) { own.clear() }
        manager?.removeAllCookies {}
    }
}
