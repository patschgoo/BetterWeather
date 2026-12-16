package app.betterweather.settings

import app.betterweather.compare.FlagText
import app.betterweather.core.consensus.Disagreement
import app.betterweather.core.consensus.DisagreementKind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

class I18nTest {
    @After fun reset() { I18n.override = null }

    @Test fun germanAndFrenchFillInTheBlanks() {
        I18n.override = Lang.DE
        assertEquals("Regen ab 14:00", t("Rain from %s", "14:00"))
        I18n.override = Lang.FR
        assertEquals("Pluie à partir de 14:00", t("Rain from %s", "14:00"))
        I18n.override = Lang.EN
        assertEquals("Rain from 14:00", t("Rain from %s", "14:00"))
    }

    @Test fun unknownTextStaysEnglish() {
        I18n.override = Lang.DE
        assertEquals("Something new", t("Something new"))
    }

    @Test fun phoneLocalesMapToTheirLanguage() {
        assertEquals(Lang.HE, Lang.of(java.util.Locale("iw", "IL")))
        assertEquals(Lang.ZH_HANT, Lang.of(java.util.Locale.TRADITIONAL_CHINESE))
        assertEquals(Lang.ZH_HANS, Lang.of(java.util.Locale.SIMPLIFIED_CHINESE))
        assertEquals(Lang.PT, Lang.of(java.util.Locale.forLanguageTag("pt-BR")))
        assertEquals(Lang.EN, Lang.of(java.util.Locale.forLanguageTag("sw-KE")))
    }

    @Test fun englishCanBeForcedOverThePhone() {
        I18n.follow("en")
        assertEquals(Lang.EN, I18n.lang)
        I18n.follow("phone")
        assertEquals(I18n.phone(), I18n.lang)
    }

    @Test fun disagreementTitlesAreTranslated() {
        val flag = Disagreement(LocalDate.of(2026, 12, 17), DisagreementKind.RAIN, "Models disagree on rain tomorrow", daysAhead = 1)
        assertEquals("Models disagree on rain tomorrow", FlagText.title(flag))
        I18n.override = Lang.DE
        assertEquals("Modelle uneinig: Regen morgen", FlagText.title(flag))
        val thursday = flag.copy(daysAhead = 2)
        assertEquals("Modelle uneinig: Regen am Donnerstag", FlagText.title(thursday))
    }

    /** Every t("…") in the app has a text in every language, with the same number of %s. */
    @Test fun everyTextHasBothTranslations() {
        val call = Regex("""\bt\("((?:[^"\\]|\\.)*)"""")
        val used = File("src/main/kotlin").walkTopDown().filter { it.extension == "kt" }
            .flatMap { f -> call.findAll(f.readText()).map { it.groupValues[1].replace("\\\"", "\"").replace("\\$", "$") } }
            .filter { !it.contains("\${") }.toSet()
        assertTrue("found only ${used.size} texts", used.size > 200)
        for (lang in Lang.entries - Lang.EN) {
            val table = Translations.of(lang) ?: error("no texts for $lang")
            assertEquals(lang.name, emptyList<String>(), used.filter { it !in table })
            for ((en, text) in table) assertEquals("$lang: $en", en.split("%s").size, text.split("%s").size)
        }
    }
}
