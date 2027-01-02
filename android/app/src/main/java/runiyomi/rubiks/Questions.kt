package runiyomi.rubiks

import android.net.Uri
import runiyomi.account.websiteLanguage
import tachiyomi.core.common.Constants

/**
 * The page of the website that explains everything, in the app's language. With [sought] in its search already, or with the question [id] open, as in
 * site/faq/order.json.
 */
fun questionsAddress(sought: String = "", id: String = "", language: String = websiteLanguage()): String {
    val words = sought.trim().take(100)
    return "${Constants.URL_WEBSITE}/faq/?lang=$language" + (if (words.isEmpty()) "" else "&q=${Uri.encode(words)}") + if (id.isEmpty()) "" else "#$id"
}
