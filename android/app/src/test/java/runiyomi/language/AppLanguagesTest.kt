package runiyomi.language

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

/** Which language is ticked for someone new, and the order of the others. */
class AppLanguagesTest {

    private val available = listOf("ar", "de", "en", "es", "fr", "he", "in", "it", "ja", "ko", "nb-NO", "pt", "pt-BR", "ru", "tr", "zh-CN", "zh-TW")

    private fun ticked(vararg phone: String) = AppLanguages.ofPhone(phone.toList(), available)

    @Test
    fun `The language of the phone is ticked, wherever it is spoken`() {
        ticked("fr-CA") shouldBe "fr"
        ticked("en-NG") shouldBe "en"
        ticked("pt-BR") shouldBe "pt-BR"
        ticked("pt-PT") shouldBe "pt"
        ticked("nb-NO") shouldBe "nb-NO"
    }

    @Test
    fun `The same language can have an old code or another script`() {
        ticked("id-ID") shouldBe "in"
        ticked("in-ID") shouldBe "in"
        ticked("iw-IL") shouldBe "he"
        ticked("zh-Hans-CN") shouldBe "zh-CN"
        ticked("zh-SG") shouldBe "zh-CN"
        ticked("zh-Hant-TW") shouldBe "zh-TW"
        ticked("zh-HK") shouldBe "zh-TW"
    }

    @Test
    fun `The second language of the phone is better than English`() {
        ticked("yo-NG", "fr-FR", "de-DE") shouldBe "fr"
        ticked("yo-NG") shouldBe "en"
        ticked() shouldBe "en"
    }

    @Test
    fun `The ticked one is on top, then those that are complete, then the others`() {
        val (complete, partly) = AppLanguages.choices(available, "ja")
        complete.first().tag shouldBe "ja"
        complete.map { it.tag }.toSet() shouldBe AppLanguages.COMPLETE.toSet()
        partly.map { it.tag }.toSet() shouldBe setOf("he", "it", "nb-NO", "tr", "zh-TW")

        // Also when the phone speaks one that is only partly there
        AppLanguages.choices(available, "tr").let { (first, others) ->
            first.take(2).map { it.tag } shouldContainExactly listOf("tr", "en")
            others.none { it.tag == "tr" } shouldBe true
        }
    }

    @Test
    fun `Each one is written in itself`() {
        val names = AppLanguages.choices(available, "en").first.associate { it.tag to it.name }
        names["fr"] shouldBe "Français"
        names["ja"] shouldBe "日本語"
        names["ar"] shouldBe "العربية"
        names["zh-CN"] shouldBe "简体中文"
        // Android only knows the English names of these
        val others = AppLanguages.choices(listOf("en", "kmr", "sdh"), "en").second.associate { it.tag to it.name }
        others["kmr"] shouldBe "Kurdî (Kurmancî)"
        others["sdh"] shouldBe "کوردی خوارگ"
    }

    @Test
    fun `The app keeps following the phone when that is what someone chose`() {
        AppLanguages.toSave("fr", phone = "fr") shouldBe ""
        AppLanguages.toSave("de", phone = "fr") shouldBe "de"
    }
}
