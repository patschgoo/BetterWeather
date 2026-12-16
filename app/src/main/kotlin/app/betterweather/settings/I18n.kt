package app.betterweather.settings

import androidx.compose.runtime.mutableStateOf
import java.util.Locale

/**
 * The languages the app speaks, each with its name in that language. Anything else on the phone falls back to
 * English. [tag] is a BCP-47 tag for dates and numbers; Chinese has two scripts.
 */
enum class Lang(val code: String, val label: String, val tag: String = code, val rtl: Boolean = false) {
    EN("en", "English"),
    DE("de", "Deutsch"), FR("fr", "Français"), ES("es", "Español"), IT("it", "Italiano"), PT("pt", "Português"),
    NL("nl", "Nederlands"), PL("pl", "Polski"), CS("cs", "Čeština"), SV("sv", "Svenska"), DA("da", "Dansk"),
    NB("nb", "Norsk"), FI("fi", "Suomi"), EL("el", "Ελληνικά"), HU("hu", "Magyar"), RO("ro", "Română"),
    TR("tr", "Türkçe"), RU("ru", "Русский"), UK("uk", "Українська"),
    AR("ar", "العربية", rtl = true), HE("he", "עברית", rtl = true), FA("fa", "فارسی", rtl = true),
    HI("hi", "हिन्दी"), ID("id", "Indonesia"), MS("ms", "Melayu"), VI("vi", "Tiếng Việt"), TH("th", "ไทย"),
    JA("ja", "日本語"), KO("ko", "한국어"),
    ZH_HANS("zh-Hans", "简体中文", "zh-Hans"), ZH_HANT("zh-Hant", "繁體中文", "zh-Hant");

    companion object {
        /** The app's language for a phone locale, or English. Handles old codes (iw, in, no) and Chinese scripts. */
        fun of(l: Locale): Lang {
            val language = when (l.language) { "iw" -> "he"; "in" -> "id"; "no", "nn" -> "nb"; else -> l.language }
            if (language == "zh") {
                val traditional = l.script == "Hant" || (l.script.isEmpty() && l.country in setOf("TW", "HK", "MO"))
                return if (traditional) ZH_HANT else ZH_HANS
            }
            return entries.firstOrNull { it.code == language } ?: EN
        }
    }
}

/**
 * Translations. Text is written in English in the code and looked up here by that English text; a %s in it is
 * filled with the arguments. Missing translations show the English text, so nothing is ever blank.
 */
object I18n {
    /** The phone's language, if the app speaks it. */
    fun phone(): Lang = Lang.of(Locale.getDefault())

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

    /** The language in use now. */
    val now: Lang get() = override ?: lang

    fun t(en: String, vararg args: Any?): String {
        val text = Translations.of(now)?.get(en) ?: en
        return if (args.isEmpty()) text else runCatching { String.format(Fmt.locale, text, *args) }.getOrElse { String.format(Fmt.locale, en, *args) }
    }
}

/** Shorthand for [I18n.t]. */
fun t(en: String, vararg args: Any?): String = I18n.t(en, *args)

/** "one", "two" … for counts in sentences where the language spells them out; digits elsewhere. */
fun countWord(n: Int): String = when (I18n.now) {
    Lang.EN -> listOf("no", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten")
    Lang.DE -> listOf("keine", "eine", "zwei", "drei", "vier", "fünf", "sechs", "sieben", "acht", "neun", "zehn")
    Lang.FR -> listOf("aucune", "une", "deux", "trois", "quatre", "cinq", "six", "sept", "huit", "neuf", "dix")
    else -> emptyList()
}.getOrNull(n) ?: String.format(Fmt.locale, "%d", n)
