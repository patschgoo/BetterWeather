package app.betterweather.settings

import androidx.compose.runtime.mutableStateOf
import java.util.Locale

/** The languages the app speaks. Anything else on the phone falls back to English. */
enum class Lang(val code: String, val label: String) { EN("en", "English"), DE("de", "Deutsch"), FR("fr", "Français") }

/**
 * Translations. Text is written in English in the code and looked up here by that English text; a %s in it is
 * filled with the arguments. Missing translations show the English text, so nothing is ever blank.
 */
object I18n {
    /** The phone's language, if the app speaks it. */
    fun phone(): Lang = when (Locale.getDefault().language) { "de" -> Lang.DE; "fr" -> Lang.FR; else -> Lang.EN }

    /**
     * True when English is picked in Settings. Compose state, so every text that went through [t] is redrawn at once
     * when the setting changes, without restarting the app or losing the open screen.
     */
    private val english = mutableStateOf(false)

    /** Called by [AppSettings] whenever the language setting is read or changed. */
    fun follow(language: String) { if (english.value != (language == "en")) english.value = language == "en" }

    /** What the app shows now: English when picked in Settings, else the phone's language. */
    val lang: Lang get() = if (english.value) Lang.EN else phone()

    /** For tests: a fixed language. */
    @Volatile var override: Lang? = null

    private fun table(l: Lang): Map<String, String>? = when (l) { Lang.EN -> null; Lang.DE -> GERMAN; Lang.FR -> FRENCH }

    fun t(en: String, vararg args: Any?): String {
        val text = table(override ?: lang)?.get(en) ?: en
        return if (args.isEmpty()) text else String.format(Fmt.locale, text, *args)
    }
}

/** Shorthand for [I18n.t]. */
fun t(en: String, vararg args: Any?): String = I18n.t(en, *args)

/** "one", "two" … for counts in sentences, in the app's language. */
fun countWord(n: Int): String = when (I18n.override ?: I18n.lang) {
    Lang.EN -> listOf("no", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten")
    Lang.DE -> listOf("keine", "eine", "zwei", "drei", "vier", "fünf", "sechs", "sieben", "acht", "neun", "zehn")
    Lang.FR -> listOf("aucune", "une", "deux", "trois", "quatre", "cinq", "six", "sept", "huit", "neuf", "dix")
}.getOrNull(n) ?: n.toString()
