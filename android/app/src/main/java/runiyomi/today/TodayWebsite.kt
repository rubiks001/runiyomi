package runiyomi.today

import android.content.Context
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.await
import eu.kanade.tachiyomi.network.jsonMime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.CacheControl
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import runiyomi.account.AccountRefusal
import runiyomi.account.websiteAddress

/** Has nothing to do with an account: no token goes with it. */
@Inject
class TodayWebsite(
    private val context: Context,
    private val network: NetworkHelper,
    private val json: Json,
) {
    /** Never from the phone's cache: [Today] decides when there is something to ask for. */
    suspend fun load(language: String): News =
        json.decodeFromString(call(GET("${websiteAddress(context)}/api/today?lang=$language", cache = CacheControl.FORCE_NETWORK)))

    suspend fun send(answer: SurveyAnswer) {
        call(POST("${websiteAddress(context)}/api/answer", body = json.encodeToString(answer).toRequestBody(jsonMime)))
    }

    private suspend fun call(request: Request): String = withContext(Dispatchers.IO) {
        network.client.newCall(request).await().use {
            if (!it.isSuccessful) throw AccountRefusal("${it.code}", it.code)
            it.body.string()
        }
    }
}
