package runiyomi.translate

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import runiyomi.account.websiteLanguage
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore

@Inject
@SingleIn(AppScope::class)
class TranslatePreferences(store: PreferenceStore) {

    /** What to translate into. Empty until someone chose it. */
    val target: Preference<String> = store.getString("translate_target", "")

    /** What the manga is in, or [DETECT]. */
    val source: Preference<String> = store.getString("translate_source", DETECT)

    /** Whether an AI does it with the reader's own key, instead of the phone. */
    val withAi: Preference<Boolean> = store.getBoolean("translate_with_ai", false)

    /** Whether the reader has the button for it. */
    val showButton: Preference<Boolean> = store.getBoolean("translate_button", true)

    /** How many of the next pages are translated before they're reached. */
    val ahead: Preference<Int> = store.getInt("translate_ahead", 2)

    /** The manga that are read translated. Other phones have other ids, so this stays here. */
    private val manga: Preference<Set<String>> = store.getStringSet(Preference.appStateKey("translate_manga"), emptySet())

    fun isOn(mangaId: Long) = "$mangaId" in manga.get()

    fun remember(mangaId: Long, isOn: Boolean) = manga.set(if (isOn) manga.get() + "$mangaId" else manga.get() - "$mangaId")

    /** What this reader most likely wants. */
    fun likelyTarget(languages: List<String>): String {
        target.get().ifEmpty { null }?.let { return it }
        val mine = websiteLanguage().let { if (it == "zh") "zh-Hans" else it }
        return mine.takeIf { it in languages } ?: "en"
    }

    companion object {
        const val DETECT = ""
    }
}
