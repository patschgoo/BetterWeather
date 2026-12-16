package app.betterweather.notes

import app.betterweather.settings.t

import app.betterweather.compare.FlagText
import app.betterweather.core.consensus.Consensus
import app.betterweather.core.consensus.DisagreementKind
import app.betterweather.core.model.SourceForecast
import app.betterweather.settings.Fmt
import app.betterweather.settings.NoteSettings
import app.betterweather.ui.theme.SourceColors
import app.betterweather.widget.WidgetArt
import app.betterweather.widget.WidgetForecastBuilder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class NoteKind { STATUS, RAIN_SOON, EVENING, MORNING }

/** One notification to show. [key] stops the same rain or the same day's note from coming twice. */
data class Note(val kind: NoteKind, val title: String, val text: String, val key: String, val tempC: Double? = null)

/** What was already shown, so each note comes once. */
data class NoteMemory(val rainKey: String? = null, val eveningDate: String? = null, val morningDate: String? = null)

/**
 * Decides which notifications to show, from the picks: a silent temperature in the status bar, a heads-up about an hour
 * before rain when most sources agree, an evening note when sources disagree about tomorrow's rain, and a morning note
 * only on days that need it (rain, frost, strong wind or a big disagreement). Pure, so it can be tested without a phone.
 */
object NoteRules {
    /** A note at a set time comes when the check runs within this many minutes after it. */
    const val WINDOW_MINUTES = 60
    const val RAIN_AHEAD_SECONDS = 75 * 60L
    const val STRONG_WIND_MS = 50 / 3.6
    const val RAIN_DAY_MM = 1.0

    /** [zone] is the place's time zone; [phoneZone] the phone's, which the set note times are in. */
    fun decide(place: String, forecasts: List<SourceForecast>, now: Long, zone: ZoneId, settings: NoteSettings, memory: NoteMemory,
               phoneZone: ZoneId = zone): List<Note> {
        if (forecasts.isEmpty() || settings.onCount == 0) return emptyList()
        val f = WidgetForecastBuilder.build(place, forecasts, now, zone)
        val local = Instant.ofEpochSecond(now).atZone(zone)
        val today = local.toLocalDate()
        val minute = Instant.ofEpochSecond(now).atZone(phoneZone).let { it.hour * 60 + it.minute }
        val consensus = Consensus()
        val days by lazy { consensus.daily(forecasts, zone) }
        val flags by lazy { consensus.disagreements(days.filter { !it.date.isBefore(today) }, today) }
        val labels = forecasts.associate { it.sourceId to SourceColors.shortName(it.sourceId, it.label) }
        val name = { id: String -> labels[id] ?: id }
        val notes = mutableListOf<Note>()

        if (settings.statusBar) notes += Note(NoteKind.STATUS, "${Fmt.temp(f.tempNow)} $place",
            "${WidgetArt.describe(f.conditionNow)} · ${Fmt.temp(f.highToday)} / ${Fmt.temp(f.lowToday)} · ${t("%s/%s agree", f.agreeNow, f.sourceCount)}",
            "status", f.tempNow)

        val start = f.rainStart
        if (settings.rainSoon && start != null && start - now in 0..RAIN_AHEAD_SECONDS && f.rainSources * 2 > f.sourceCount) {
            val key = "rain:$start"
            if (memory.rainKey != key) {
                val end = f.rainEnd ?: (start + 3600)
                val amount = f.hours.filter { it.time in start until end }.sumOf { it.rainMedian }
                notes += Note(NoteKind.RAIN_SOON, t("Rain from %s", Fmt.time(start, zone)),
                    t("%s of %s sources agree", f.rainSources, f.sourceCount) + " · " + t("about %s", Fmt.rain(amount)), key)
            }
        }

        if (settings.eveningDisagree && inWindow(minute, settings.eveningAt) && memory.eveningDate != today.toString()) {
            val tomorrow = today.plusDays(1)
            val flag = flags.firstOrNull { it.date == tomorrow && it.kind == DisagreementKind.RAIN }
            val day = days.firstOrNull { it.date == tomorrow }
            // The key is today's date either way, so the evening is checked once.
            notes += if (flag != null && day != null) Note(NoteKind.EVENING, t("Sources disagree about tomorrow's rain"),
                FlagText.detail(flag, day, name), "evening:$today")
            else Note(NoteKind.EVENING, "", "", "evening:$today")
        }

        if (settings.morning && inWindow(minute, settings.morningAt) && memory.morningDate != today.toString()) {
            notes += morning(today, days.firstOrNull { it.date == today }, flags.filter { it.date == today }.isNotEmpty(), f, zone)
                ?: Note(NoteKind.MORNING, "", "", "morning:$today")
        }
        return notes
    }

    private fun inWindow(minute: Int, at: Int) = (minute - at + 24 * 60) % (24 * 60) < WINDOW_MINUTES

    private fun morning(today: LocalDate, day: app.betterweather.core.consensus.ConsensusDay?, disagree: Boolean,
                        f: app.betterweather.widget.WidgetForecast, zone: ZoneId): Note? {
        if (day == null) return null
        val reasons = buildList {
            val low = day.low?.median
            if (low != null && low <= 0.0) add(t("frost (low %s)", Fmt.temp(low)))
            val rain = day.rain?.median
            if (rain != null && rain >= RAIN_DAY_MM) add(f.rainStart?.let { t("rain from %s", Fmt.time(it, zone)) } ?: t("rain, about %s", Fmt.rain(rain)))
            val wind = day.maxWind?.median
            if (wind != null && wind >= STRONG_WIND_MS) add(t("strong wind up to %s", Fmt.wind(wind)))
            if (disagree) add(t("sources disagree about today"))
        }
        if (reasons.isEmpty()) return null
        val title = reasons.joinToString(", ").replaceFirstChar { it.uppercase(Fmt.locale) }
        return Note(NoteKind.MORNING, title, t("High %s · low %s", Fmt.temp(day.high?.median), Fmt.temp(day.low?.median)) + " · " + t("%s/%s agree", f.agreeNow, f.sourceCount), "morning:$today")
    }
}
