package runiyomi.account

import android.content.Context
import android.os.Build
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.await
import eu.kanade.tachiyomi.network.jsonMime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.CacheControl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import tachiyomi.core.common.Constants
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

/**
 * Ways to sign in that are switched on.
 *
 * @param terms which terms count now.
 */
@Serializable
data class AccountDoors(val google: Boolean = false, val email: Boolean = false, val terms: String = "")

/** What shows that someone is who they say: the code from the email, or the ticket Google's answer led to. */
sealed interface Proof {
    data class Email(val email: String, val code: String) : Proof
    data class Google(val ticket: String, val secret: String) : Proof
}

/**
 * @param made whether the account is new.
 * @param agreed whether the account has accepted the terms.
 */
@Serializable
class SignedIn(val token: String, val made: Boolean = false, val agreed: Boolean = true)

/** What the account says about itself. Times are in milliseconds since 1970. */
@Serializable
data class AccountInfo(val saved: Saved? = null, val older: Long? = null, val agreed: Boolean = true) {
    @Serializable
    data class Saved(val at: Long = 0, val size: Int = 0)
}

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<AccountServer>())
class AccountWebsite(
    private val context: Context,
    private val network: NetworkHelper,
    private val preferences: AccountPreferences,
    private val json: Json,
) : AccountServer {

    private val address by lazy { websiteAddress(context) }

    suspend fun doors(): AccountDoors = json.decodeFromString(text("GET", "/api/options"))

    /** @param isNew whether someone wants to create an account. The email says so if there is one already, or none yet. */
    suspend fun sendCode(email: String, language: String, isNew: Boolean) {
        call("POST", "/api/code", json.encodeToString(CodeRequest(email, language, isNew)).toRequestBody(jsonMime)) {}
    }

    /**
     * @param isNew whether an account may be made. If not and there is none, the refusal says "none" and the same proof can be used again.
     */
    suspend fun signIn(proof: Proof, language: String, isNew: Boolean): SignedIn {
        val request = when (proof) {
            is Proof.Email -> SignInRequest(language, device(), isNew, email = proof.email, code = proof.code)
            is Proof.Google -> SignInRequest(language, device(), isNew, ticket = proof.ticket, secret = proof.secret)
        }
        return json.decodeFromString(text("POST", "/api/login", json.encodeToString(request).toRequestBody(jsonMime)))
    }

    /** For the email that says who signed in. */
    private fun device() = "Runiyomi (${Build.MODEL}, Android ${Build.VERSION.RELEASE})"

    /** Where signing in with Google starts. The website only learns what the [secret] hashes to. */
    fun googleAddress(secret: String): String {
        val challenge = MessageDigest.getInstance("SHA-256").digest(secret.toByteArray()).joinToString("") { "%02x".format(it) }
        return "$address/auth/google?challenge=$challenge&to=${if (BuildConfig.DEBUG) "dev" else "app"}"
    }

    fun newSecret(): String = ByteArray(32).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }

    suspend fun info(): AccountInfo = json.decodeFromString(text("GET", "/api/account"))

    /** @param token of an account that isn't used on this phone yet. This is the same for the others below. */
    suspend fun agree(terms: String, token: String? = null) =
        call("POST", "/api/agree", json.encodeToString(Agreement(terms)).toRequestBody(jsonMime), token) {}

    suspend fun signOut(token: String? = null) = call("POST", "/api/logout", ByteArray(0).toRequestBody(), token) {}

    suspend fun delete(token: String? = null) = call("DELETE", "/api/account", token = token) {}

    override suspend fun load(have: Int?): Loaded = call("GET", if (have == null) "/api/library" else "/api/library?have=$have") {
        val which = it.header("X-Account") ?: throw IOException("Not an answer of the website")
        when (it.code) {
            204 -> Loaded.Nothing(which)
            304 -> Loaded.Same(which)
            else -> Loaded.Save(which, it.header("X-Version")!!.toInt(), it.body.bytes())
        }
    }

    override suspend fun loadOlder(): ByteArray? = call("GET", "/api/library?older") { if (it.code == 200) it.body.bytes() else null }

    override suspend fun save(on: Int, file: ByteArray): Int {
        val answer = text("PUT", "/api/library?on=$on", file.toRequestBody("application/octet-stream".toMediaType()))
        return json.decodeFromString<NewVersion>(answer).version
    }

    /** @param read what to take from the answer. It may still be on its way, so reading it is for the background too. */
    private suspend fun <T> call(
        method: String,
        path: String,
        body: RequestBody? = null,
        token: String? = null,
        read: (Response) -> T,
    ): T = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(address + path)
            .method(method, body)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .apply { (token ?: preferences.token.get()).let { if (it.isNotEmpty()) header("Authorization", "Bearer $it") } }
            .build()
        network.client.newCall(request).await().use {
            if (it.code < 400) return@withContext read(it)
            val reason = runCatching { json.decodeFromString<Reason>(it.body.string()).error }.getOrDefault("broken")
            throw AccountRefusal(reason, it.code, it.header("Retry-After")?.toLongOrNull())
        }
    }

    private suspend fun text(method: String, path: String, body: RequestBody? = null): String = call(method, path, body) { it.body.string() }

    @Serializable
    private class CodeRequest(val email: String, val lang: String, val new: Boolean)

    @Serializable
    private class SignInRequest(
        val lang: String,
        val device: String,
        val new: Boolean,
        val email: String? = null,
        val code: String? = null,
        val ticket: String? = null,
        val secret: String? = null,
    )

    @Serializable
    private class Agreement(val terms: String)

    @Serializable
    private class NewVersion(val version: Int)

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
