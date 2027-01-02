package runiyomi.account

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import eu.kanade.tachiyomi.network.jsonMime
import kotlinx.serialization.Serializable
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException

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

/** An account that was deleted. Until [goneAt] it can come back, with the same [proof]. In milliseconds since 1970. */
data class Leaving(val proof: Proof, val goneAt: Long) {
    companion object {
        /** @return what someone is asked, when the website said no because their account was deleted. */
        fun of(refusal: AccountRefusal, proof: Proof, now: Long = System.currentTimeMillis()): Leaving? =
            if (refusal.reason == "leaving") Leaving(proof, now + (refusal.waitSeconds ?: 0) * 1000) else null
    }
}

/** What the website says after deleting: until when the account can come back. Nothing when there was nothing in it. */
@Serializable
private class Deleted(val until: Long)

internal fun Website.goneAt(answer: String): Long? = if (answer.isBlank()) null else json.decodeFromString<Deleted>(answer).until

/** What goes along with deleting, for the email about it. The website only writes to the address that the account belongs to. */
@Serializable
internal class Goodbye(val email: String?, val lang: String, val device: String)

/**
 * @param made whether the account is new.
 * @param back whether it was deleted, and is there again now.
 * @param agreed whether the account has accepted the terms.
 */
@Serializable
class SignedIn(val token: String, val made: Boolean = false, val agreed: Boolean = true, val back: Boolean = false)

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
    private val website: Website,
    private val preferences: AccountPreferences,
) : AccountServer {

    private val json get() = website.json

    suspend fun doors(): AccountDoors = json.decodeFromString(text("GET", "/api/options"))

    /** @param isNew whether someone wants to create an account. The email says so if there is one already, or none yet. */
    suspend fun sendCode(email: String, language: String, isNew: Boolean) {
        call("POST", "/api/code", json.encodeToString(CodeRequest(email, language, isNew)).toRequestBody(jsonMime)) {}
    }

    /**
     * @param isNew whether an account may be made. If not and there is none, the refusal says "none" and the same proof can be used again.
     * @param back whether an account that was deleted may come back. If not, the refusal says "leaving", and until when it can.
     */
    suspend fun signIn(proof: Proof, language: String, isNew: Boolean, back: Boolean = false): SignedIn {
        val request = when (proof) {
            is Proof.Email -> SignInRequest(language, website.device, isNew, back, email = proof.email, code = proof.code)
            is Proof.Google -> SignInRequest(language, website.device, isNew, back, ticket = proof.ticket, secret = proof.secret)
        }
        return json.decodeFromString(text("POST", "/api/login", json.encodeToString(request).toRequestBody(jsonMime)))
    }

    fun googleAddress(secret: String): String = website.googleAddress(secret)

    fun newSecret(): String = website.newSecret()

    suspend fun info(): AccountInfo = json.decodeFromString(text("GET", "/api/account"))

    /** @param token of an account that isn't used on this phone yet. This is the same for the others below. */
    suspend fun agree(terms: String, token: String? = null) =
        call("POST", "/api/agree", json.encodeToString(Agreement(terms)).toRequestBody(jsonMime), token) {}

    suspend fun signOut(token: String? = null) = call("POST", "/api/logout", ByteArray(0).toRequestBody(), token) {}

    /** @return until when the account can come back, or null when nothing was in it and it's gone. */
    suspend fun delete(token: String? = null): Long? {
        val goodbye = Goodbye(preferences.email.get().ifEmpty { null }, websiteLanguage(), website.device)
        return website.goneAt(call("DELETE", "/api/account", website.body(goodbye), token) { it.body.string() })
    }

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

    /** @param token of an account that isn't used on this phone yet. */
    private suspend fun <T> call(method: String, path: String, body: RequestBody? = null, token: String? = null, read: (Response) -> T): T =
        website.call(method, path, token ?: preferences.token.get(), body, read)

    private suspend fun text(method: String, path: String, body: RequestBody? = null): String = call(method, path, body) { it.body.string() }

    @Serializable
    private class CodeRequest(val email: String, val lang: String, val new: Boolean)

    @Serializable
    private class SignInRequest(
        val lang: String,
        val device: String,
        val new: Boolean,
        val back: Boolean,
        val email: String? = null,
        val code: String? = null,
        val ticket: String? = null,
        val secret: String? = null,
    )

    @Serializable
    private class Agreement(val terms: String)

    @Serializable
    private class NewVersion(val version: Int)

}
