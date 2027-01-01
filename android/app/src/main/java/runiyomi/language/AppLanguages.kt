package runiyomi.language

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.LocaleManagerCompat
import androidx.core.os.LocaleListCompat
import eu.kanade.tachiyomi.util.system.LocaleHelper
import org.xmlpull.v1.XmlPullParser
import tachiyomi.i18n.R
import java.util.Locale

/** The languages of the app, for someone new to choose from. */
object AppLanguages {

    /** Everything is translated into these. In the others, what Runiyomi added itself is in English. */
    val COMPLETE = listOf("en", "ar", "de", "es", "fr", "in", "ja", "ko", "pt-BR", "pt", "ru", "zh-CN")
    private const val ENGLISH = "en"

    /** @param name the language written in itself, as that is what people look for. */
    data class Choice(val tag: String, val name: String)

    /** @return what the phone is set to, in the order that someone prefers. */
    fun phone(context: Context): List<String> = LocaleManagerCompat.getSystemLocales(context).let { all -> List(all.size()) { all[it]!!.toLanguageTag() } }

    fun available(context: Context): List<String> = buildList {
        val parser = context.resources.getXml(R.xml.locales_config)
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG || parser.name != "locale") continue
            (0..<parser.attributeCount).firstOrNull { parser.getAttributeName(it) == "name" }?.let { add(parser.getAttributeValue(it)) }
        }
    }

    /** @return the one the app is in by itself: the first language of the phone that it has, or English. */
    fun ofPhone(phone: List<String>, available: List<String>): String {
        for (wanted in phone.map(Locale::forLanguageTag)) {
            val same = available.filter { code(Locale.forLanguageTag(it)) == code(wanted) }
            same.firstOrNull { script(Locale.forLanguageTag(it)) == script(wanted) && Locale.forLanguageTag(it).country == wanted.country }?.let { return it }
            same.filter { script(Locale.forLanguageTag(it)) == script(wanted) }.minByOrNull { it.length }?.let { return it }
        }
        return ENGLISH
    }

    /** @return the complete ones with [first] on top of them, and the others. */
    fun choices(available: List<String>, first: String): Pair<List<Choice>, List<Choice>> {
        val (complete, partly) = available.partition { it in COMPLETE }
        val top = listOf(first, ENGLISH).distinct()
        return (top + (complete - top.toSet()).sortedBy(::nameOf)).map(::choice) to (partly - first).sortedBy(::nameOf).map(::choice)
    }

    /** @return the tag to keep. None, when it is what the phone says anyway, so that the app goes on following it. */
    fun toSave(chosen: String, phone: String): String = if (chosen == phone) "" else chosen

    fun use(tag: String) = AppCompatDelegate.setApplicationLocales(if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag))

    private fun choice(tag: String) = Choice(tag, nameOf(tag))

    private fun nameOf(tag: String) = when (tag) {
        // Shorter than what Android says, and how people write it
        "zh-CN" -> "简体中文"
        "zh-TW" -> "繁體中文"
        // Android has no own name for these two
        "kmr" -> "Kurdî (Kurmancî)"
        "sdh" -> "کوردی خوارگ"
        else -> LocaleHelper.getLocalizedDisplayName(tag)
    }

    /** Java has used other codes for these at different times. */
    private fun code(locale: Locale) = when (val code = locale.language) {
        "id" -> "in"
        "iw" -> "he"
        "ji" -> "yi"
        "no" -> "nb"
        "tl" -> "fil"
        else -> code
    }

    /** Chinese is the one that differs so much that it isn't the same language here. */
    private fun script(locale: Locale) = when {
        locale.language != "zh" -> ""
        locale.script.isNotEmpty() -> locale.script
        locale.country in setOf("TW", "HK", "MO") -> "Hant"
        else -> "Hans"
    }
}
