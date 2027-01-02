package app.betterweather.settings

import android.content.Context
import android.text.format.DateFormat
import app.betterweather.core.model.PrecipitationUnit
import app.betterweather.core.model.SourceForecast
import app.betterweather.core.model.TemperatureUnit
import app.betterweather.core.model.Units
import app.betterweather.core.model.WindUnit
import app.betterweather.ui.theme.ThemeChoice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** The four notifications from the notification picks; all start off. Times are minutes after midnight. */
data class NoteSettings(
    val statusBar: Boolean = false,
    val rainSoon: Boolean = false,
    val eveningDisagree: Boolean = false,
    val morning: Boolean = false,
    val eveningAt: Int = 20 * 60,
    val morningAt: Int = 7 * 60,
) {
    val onCount: Int get() = listOf(statusBar, rainSoon, eveningDisagree, morning).count { it }
}

/** How sunrise, sunset and the twilights show on Today: a line in the weather card, or a card of their own. */
enum class SunStyle(val label: String) {
    LINE("Line in the weather card"), BAR("Light bar"), ARC("Sun arc"), TILES("Morning and evening"),
}

/** Everything on the Settings tab. Kept on the phone in plain preferences, so widgets can read it too. */
data class SettingsValues(
    val theme: ThemeChoice = ThemeChoice.SYSTEM,
    val temperature: TemperatureUnit = TemperatureUnit.CELSIUS,
    val wind: WindUnit = WindUnit.KILOMETRES_PER_HOUR,
    val rain: PrecipitationUnit = PrecipitationUnit.MILLIMETRES,
    val clock24: Boolean = true,
    /** Sources switched off; the consensus uses the rest. */
    val sourcesOff: Set<String> = emptySet(),
    /** Background key for widgets that have not picked their own. */
    val widgetBackground: String = "glass",
    val refreshMinutes: Int = 30,
    /** Launcher icon: "lines", "sun" or "ring" (see [AppIcon]). */
    val appIcon: String = "lines",
    /** Look for a new version once a day when the app opens. */
    val updateCheck: Boolean = true,
    val notes: NoteSettings = NoteSettings(),
    /** "phone": the phone's language (German, French or English); "en": always English. */
    val language: String = "phone",
    /** Sources count by how accurate they were near the place; off: the fixed rule (local models count double). */
    val measuredWeights: Boolean = true,
    /** How sunrise and sunset show on Today. */
    val sunStyle: SunStyle = SunStyle.LINE,
    /** Whether the sun times on Today are open (all six times) or closed (sunrise and sunset); remembered. */
    val sunOpen: Boolean = false,
    /** ▲ or ▼ beside far-off values in the day table, saying which way they are off. */
    val outlierArrows: Boolean = false,
    /** Notifications when the forecast changes, and the plans watched closely. */
    val changes: app.betterweather.changes.ChangeSettings = app.betterweather.changes.ChangeSettings(),
)

object AppSettings {
    private const val FILE = "settings"
    private val _state = MutableStateFlow(SettingsValues())
    val state: StateFlow<SettingsValues> = _state
    val current: SettingsValues get() = _state.value

    /** Reads the saved settings. Units the person never chose follow the phone's region and clock. */
    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val region = Locale.getDefault().country
        val us = region in setOf("US", "LR", "MM")
        val milesRegion = us || region == "GB"
        fun <T : Enum<T>> enumOf(values: Array<T>, key: String, fallback: T) =
            p.getString(key, null)?.let { k -> values.firstOrNull { it.name == k } } ?: fallback
        val notes = NoteSettings(
            statusBar = p.getBoolean("note_status", false), rainSoon = p.getBoolean("note_rain", false),
            eveningDisagree = p.getBoolean("note_evening", false), morning = p.getBoolean("note_morning", false),
            eveningAt = p.getInt("note_evening_at", 20 * 60), morningAt = p.getInt("note_morning_at", 7 * 60),
        )
        _state.value = SettingsValues(
            theme = enumOf(ThemeChoice.entries.toTypedArray(), "theme", ThemeChoice.SYSTEM),
            temperature = enumOf(TemperatureUnit.entries.toTypedArray(), "temperature", if (us) TemperatureUnit.FAHRENHEIT else TemperatureUnit.CELSIUS),
            wind = enumOf(WindUnit.entries.toTypedArray(), "wind", if (milesRegion) WindUnit.MILES_PER_HOUR else WindUnit.KILOMETRES_PER_HOUR),
            rain = enumOf(PrecipitationUnit.entries.toTypedArray(), "rain", if (us) PrecipitationUnit.INCHES else PrecipitationUnit.MILLIMETRES),
            clock24 = if (p.contains("clock24")) p.getBoolean("clock24", true) else DateFormat.is24HourFormat(context),
            sourcesOff = p.getStringSet("sources_off", emptySet()).orEmpty().toSet(),
            widgetBackground = p.getString("widget_background", "glass") ?: "glass",
            refreshMinutes = p.getInt("refresh_minutes", 30),
            appIcon = p.getString("app_icon", "lines") ?: "lines",
            updateCheck = p.getBoolean("update_check", true),
            notes = notes,
            language = p.getString("language", "phone") ?: "phone",
            measuredWeights = p.getBoolean("measured_weights", true),
            sunStyle = enumOf(SunStyle.entries.toTypedArray(), "sun_style", SunStyle.LINE),
            sunOpen = p.getBoolean("sun_open", false),
            outlierArrows = p.getBoolean("outlier_arrows", false),
            changes = app.betterweather.changes.ChangeSettings(
                on = p.getBoolean("change_on", false),
                level = enumOf(app.betterweather.changes.ChangeLevel.entries.toTypedArray(), "change_level", app.betterweather.changes.ChangeLevel.WEATHER),
                days = p.getInt("change_days", 3),
                better = p.getBoolean("change_better", true),
                eveningAt = p.getInt("change_evening_at", 18 * 60),
                plans = app.betterweather.changes.ChangeStore.decodePlans(p.getString("change_plans", null)),
            ),
        )
        I18n.follow(current.language)
    }

    /** Saves a change and tells open screens. Only values that differ from before are written. */
    fun update(context: Context, change: (SettingsValues) -> SettingsValues) {
        val before = _state.value
        val after = change(before)
        if (after == before) return
        _state.value = after
        I18n.follow(after.language)
        val e = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
        if (after.theme != before.theme) e.putString("theme", after.theme.name)
        if (after.temperature != before.temperature) e.putString("temperature", after.temperature.name)
        if (after.wind != before.wind) e.putString("wind", after.wind.name)
        if (after.rain != before.rain) e.putString("rain", after.rain.name)
        if (after.clock24 != before.clock24) e.putBoolean("clock24", after.clock24)
        if (after.sourcesOff != before.sourcesOff) e.putStringSet("sources_off", after.sourcesOff)
        if (after.widgetBackground != before.widgetBackground) e.putString("widget_background", after.widgetBackground)
        if (after.refreshMinutes != before.refreshMinutes) e.putInt("refresh_minutes", after.refreshMinutes)
        if (after.appIcon != before.appIcon) e.putString("app_icon", after.appIcon)
        if (after.updateCheck != before.updateCheck) e.putBoolean("update_check", after.updateCheck)
        if (after.language != before.language) e.putString("language", after.language)
        if (after.measuredWeights != before.measuredWeights) e.putBoolean("measured_weights", after.measuredWeights)
        if (after.sunStyle != before.sunStyle) e.putString("sun_style", after.sunStyle.name)
        if (after.sunOpen != before.sunOpen) e.putBoolean("sun_open", after.sunOpen)
        if (after.outlierArrows != before.outlierArrows) e.putBoolean("outlier_arrows", after.outlierArrows)
        val c = after.changes
        if (c != before.changes) e.putBoolean("change_on", c.on).putString("change_level", c.level.name).putInt("change_days", c.days)
            .putBoolean("change_better", c.better).putInt("change_evening_at", c.eveningAt)
            .putString("change_plans", app.betterweather.changes.ChangeStore.encodePlans(c.plans))
        val n = after.notes
        e.putBoolean("note_status", n.statusBar).putBoolean("note_rain", n.rainSoon).putBoolean("note_evening", n.eveningDisagree)
            .putBoolean("note_morning", n.morning).putInt("note_evening_at", n.eveningAt).putInt("note_morning_at", n.morningAt)
        e.apply()
    }

    /** For tests: start from given values without touching storage. */
    fun setForTest(values: SettingsValues) { _state.value = values; I18n.follow(values.language) }

    /**
     * The forecasts the consensus should use: those from sources that are on, weighted by measured accuracy unless
     * that is switched off.
     */
    fun keep(forecasts: List<SourceForecast>): List<SourceForecast> {
        val weighed = if (current.measuredWeights) forecasts else forecasts.map { if (it.skillWeight == null) it else it.copy(skillWeight = null) }
        val off = current.sourcesOff
        if (off.isEmpty()) return weighed
        return weighed.filter { it.sourceId !in off }.ifEmpty { weighed }
    }
}

/** Shows numbers and times in the person's units. Maths stays in °C, m/s and mm. */
object Fmt {
    private val s get() = AppSettings.current

    /** Language and region for dates, weekdays and numbers: the phone's, or English when the app shows English. */
    val locale: Locale get() = I18n.now.let { l ->
        val phone = Locale.getDefault()
        if (Lang.of(phone) == l) phone else Locale.forLanguageTag(l.tag)
    }

    fun tempValue(celsius: Double): Double = Units.temperature(celsius, s.temperature)
    fun temp(celsius: Double?): String = celsius?.let { "${tempValue(it).roundToInt()}°" } ?: "–"
    /** A difference in temperature, e.g. "5°" (9° in Fahrenheit). */
    fun tempDelta(celsius: Double): String = "${(if (s.temperature == TemperatureUnit.FAHRENHEIT) celsius * 1.8 else celsius).roundToInt()}°"

    fun windValue(ms: Double): Int = Units.wind(ms, s.wind).roundToInt()
    val windUnit: String get() = when (s.wind) {
        WindUnit.KILOMETRES_PER_HOUR -> "km/h"
        WindUnit.METRES_PER_SECOND -> "m/s"
        WindUnit.MILES_PER_HOUR -> "mph"
        WindUnit.KNOTS -> "kn"
        WindUnit.BEAUFORT -> "Bft"
    }
    fun windFromKmh(kmh: Double?): String = kmh?.let { windValue(it / 3.6).toString() } ?: "–"
    fun wind(ms: Double?): String = ms?.let { "${windValue(it)} $windUnit" } ?: "–"

    val inches: Boolean get() = s.rain == PrecipitationUnit.INCHES
    val rainUnit: String get() = if (inches) "in" else "mm"
    /** Rain amount without the unit: one decimal in mm, two in inches. */
    fun rainValue(mm: Double): String =
        if (s.rain == PrecipitationUnit.INCHES) "%.2f".format(locale, Units.precipitation(mm, s.rain))
        else "%.1f".format(locale, mm)
    fun rain(mm: Double?): String = mm?.let { "${rainValue(it)} $rainUnit" } ?: "–"

    fun time(epochSeconds: Long, zone: ZoneId): String =
        DateTimeFormatter.ofPattern(if (s.clock24) "HH:mm" else "h:mm a", locale).format(Instant.ofEpochSecond(epochSeconds).atZone(zone))
    fun time(t: java.time.temporal.TemporalAccessor): String =
        DateTimeFormatter.ofPattern(if (s.clock24) "HH:mm" else "h:mm a", locale).format(t)
    /** Just the hour, for hour tiles and chart axes: "14" or "2 PM". */
    fun hour(epochSeconds: Long, zone: ZoneId): String =
        DateTimeFormatter.ofPattern(if (s.clock24) "HH" else "h a", locale).format(Instant.ofEpochSecond(epochSeconds).atZone(zone))
    /** Minutes after midnight as a clock time. */
    fun clock(minutes: Int): String = time(java.time.LocalTime.of(minutes / 60, minutes % 60))
}
