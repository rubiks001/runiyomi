package runiyomi.account

import android.content.Context
import android.os.Build
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.await
import eu.kanade.tachiyomi.network.jsonMime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.CacheControl
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import tachiyomi.core.common.Constants
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

/** What readers, authors and admins have in common when they talk to the website. None of them knows the token of another. */
@Inject
@SingleIn(AppScope::class)
class Website(
    context: Context,
    private val network: NetworkHelper,
    val json: Json,
) {
    private val address by lazy { websiteAddress(context) }

    /** @param read what to take from the answer. It may still be on its way, so reading it is for the background too. */
    suspend fun <T> call(method: String, path: String, token: String, body: RequestBody? = null, read: (Response) -> T): T = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(address + path)
            .method(method, body)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .apply { if (token.isNotEmpty()) header("Authorization", "Bearer $token") }
            .build()
        network.client.newCall(request).await().use {
            if (it.code < 400) return@withContext read(it)
            val reason = runCatching { json.decodeFromString<Reason>(it.body.string()).error }.getOrDefault("broken")
            throw AccountRefusal(reason, it.code, it.header("Retry-After")?.toLongOrNull())
        }
    }

    suspend fun text(method: String, path: String, token: String, body: RequestBody? = null): String = call(method, path, token, body) { it.body.string() }

    inline fun <reified T> body(value: T): RequestBody = json.encodeToString(value).toRequestBody(jsonMime)

    /** For the email that says who signed in. */
    val device = "Runiyomi (${Build.MODEL}, Android ${Build.VERSION.RELEASE})"

    /**
     * Where signing in with Google starts. The website only learns what the [secret] hashes to.
     *
     * @param door "author" or "admin", or nothing for a reader.
     */
    fun googleAddress(secret: String, door: String? = null): String {
        val challenge = MessageDigest.getInstance("SHA-256").digest(secret.toByteArray()).joinToString("") { "%02x".format(it) }
        return "$address/auth/google?challenge=$challenge&to=${listOfNotNull(if (BuildConfig.DEBUG) "dev" else "app", door).joinToString("-")}"
    }

    fun newSecret(): String = ByteArray(32).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }

    @Serializable
    private class Reason(val error: String = "broken")
}

/** Builds for trying things out can use a server on the computer. */
internal fun websiteAddress(context: Context): String {
    val other = File(context.filesDir, "account-server.txt")
    return if (BuildConfig.DEBUG && other.exists()) other.readText().trim() else Constants.URL_WEBSITE
}

/** The app's language as the website writes it. Android still uses an old code for Indonesian. */
fun websiteLanguage(): String = Locale.getDefault().language.let { if (it == "in") "id" else it }
