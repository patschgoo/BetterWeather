package app.betterweather.changes

import app.betterweather.notes.NoteRules
import app.betterweather.settings.Fmt
import app.betterweather.settings.t
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

/** The "when the forecast changes" settings: on/off, what counts, how far ahead, good news too, the evening time, plans. */
data class ChangeSettings(
    val on: Boolean = false,
    val level: ChangeLevel = ChangeLevel.WEATHER,
    /** Days watched, today included: 2, 3 or 7. */
    val days: Int = 3,
    val better: Boolean = true,
    /** When changes for later days come, minutes after midnight. */
    val eveningAt: Int = 18 * 60,
    val plans: List<Plan> = emptyList(),
)

/** A day that keeps flipping: quiet about it until it has stayed the same for [ChangeNotes.SETTLE_HOURS]. */
data class Shaky(val since: Long, val sig: String, val changedAt: Long)

/** What was already told, so each change comes once. Keys are [Change.key]s, plan keys and topics. */
data class ChangeMemory(
    val told: Map<String, Long> = emptyMap(),
    /** Per topic ([Change.topic]): whether the last change told was for the worse, and when. */
    val lastWorse: Map<String, Pair<Boolean, Long>> = emptyMap(),
    val shaky: Map<String, Shaky> = emptyMap(),
    /** The day the evening note was last checked. */
    val eveningDate: String? = null,
)

enum class ChangeNoteType { CHANGE, EVENING, SHAKY, PLAN, PLAN_EVE }

/** One day part's icons for the before/after rows of a notification. */
data class PartIcons(val label: String, val before: app.betterweather.core.model.Condition, val after: app.betterweather.core.model.Condition,
                     val night: Boolean, val tempC: Double?)

/** One notification about changes. [tag] replaces an older note about the same thing. */
data class ChangeNote(
    val type: ChangeNoteType,
    val tag: String,
    val title: String,
    val text: String,
    val worse: Boolean? = null,
    /** The day a tap opens in Compare. */
    val date: LocalDate? = null,
    val parts: List<PartIcons> = emptyList(),
    /** The evening note's lines, one per change. */
    val lines: List<String> = emptyList(),
)

/**
 * Decides which change notifications to show: changes in the next 12 hours right away (not 22:00 to 07:00), later
 * days together at the evening time, one "keeps flipping" note instead of a note per flip, and plans watched closely.
 * Pure, so it can be tested without a phone.
 */
object ChangeNotes {
    const val QUIET_FROM = 22 * 60
    const val QUIET_UNTIL = 7 * 60
    const val FLIP_HOURS = 36
    const val SETTLE_HOURS = 12

    fun decide(
        before: Snapshot?, after: Snapshot, now: Long, zone: ZoneId, settings: ChangeSettings, memory: ChangeMemory,
        phoneZone: ZoneId = zone, where: app.betterweather.core.model.Location? = null,
    ): Pair<List<ChangeNote>, ChangeMemory> {
        if (!settings.on) return emptyList<ChangeNote>() to memory
        val local = Instant.ofEpochSecond(now).atZone(zone)
        val today = local.toLocalDate()
        val minute = Instant.ofEpochSecond(now).atZone(phoneZone).let { it.hour * 60 + it.minute }
        val quiet = minute >= QUIET_FROM || minute < QUIET_UNTIL
        val eveningOf = NoteRules.windowDay(now, settings.eveningAt, phoneZone)
        val evening = eveningOf != null && memory.eveningDate != eveningOf.toString()

        val told = memory.told.filterValues { now - it < 4 * 86_400 }.toMutableMap()
        val lastWorse = memory.lastWorse.filterValues { now - it.second < 4 * 86_400 }.toMutableMap()
        val shaky = memory.shaky.filterKeys { k -> runCatching { !LocalDate.parse(k.substringBefore('|')).isBefore(today) }.getOrDefault(false) }
            .mapValues { (topic, s) ->
                val sig = signature(topic, after, zone, now, where)
                if (sig != s.sig) s.copy(sig = sig, changedAt = now) else s
            }.filterValues { now - it.changedAt < SETTLE_HOURS * 3600L }.toMutableMap()

        val notes = ArrayList<ChangeNote>()
        val later = ArrayList<ChangeNote>()
        val changes = before?.let { ChangeRules.changes(it, after, now, zone, settings.level, settings.days, where) }.orEmpty()
            .filter { settings.better || it.worse != false }
        for (c in changes) {
            if (wasTold(c, told.keys) || c.topic in shaky) continue
            val soon = c.startsAt - now <= ChangeRules.SOON_HOURS * 3600L
            if (soon && quiet) continue
            val last = lastWorse[c.topic]
            val flip = last != null && c.worse != null && last.first != c.worse && now - last.second < FLIP_HOURS * 3600L
            val note = if (flip) shakyNote(c, today, zone) else single(c, today, zone)
            if (soon) notes += note else if (evening) later += note else continue
            told[c.key] = now
            if (flip) shaky[c.topic] = Shaky(now, signature(c.topic, after, zone, now, where), now)
            else c.worse?.let { lastWorse[c.topic] = it to now }
        }
        if (later.size == 1) notes += later.single()
        else if (later.size > 1) notes += ChangeNote(ChangeNoteType.EVENING, "evening", t("Changes for the next days"),
            later.joinToString(" · ") { it.title }, later.firstOrNull { it.worse == true }?.worse ?: later.first().worse,
            later.minOf { it.date ?: today }, lines = later.map { it.title })

        // Plans: every change counts, right away (outside the quiet hours), and a note the evening before.
        settings.plans.filter { !it.date.isBefore(today) }.forEach { p ->
            val end = p.date.atStartOfDay(zone).toEpochSecond() + p.untilMin * 60L
            if (end <= now) return@forEach
            val a = ChangeRules.plan(after, p, zone) ?: return@forEach
            val b = before?.let { ChangeRules.plan(it, p, zone) }
            if (b != null && !quiet) {
                val diffs = ChangeRules.planChange(b, a)
                val key = "plan|${p.id}|" + diffs.joinToString(",")
                if (diffs.isNotEmpty() && key !in told) {
                    notes += planNote(p, b, a, today)
                    told[key] = now
                }
            }
            val eveKey = "plan-eve|${p.id}|${p.date}"
            if (p.date == today.plusDays(1) && eveningOf != null && eveKey !in told) {
                notes += ChangeNote(ChangeNoteType.PLAN_EVE, "plan:${p.id}", t("Tomorrow: %s", p.name), planSummary(p, a), date = p.date)
                told[eveKey] = now
            }
        }
        val memoryAfter = ChangeMemory(told, lastWorse, shaky, if (evening) eveningOf.toString() else memory.eveningDate)
        return notes to memoryAfter
    }

    /**
     * Told already? Rain names the day parts it changes, and that list shrinks as the day goes on (the morning is over,
     * a part turns unsure), so it is enough that every part left was told in its present state.
     */
    private fun wasTold(c: Change, told: Set<String>): Boolean {
        if (c.key in told) return true
        if (c.kind != ChangeKind.RAIN) return false
        val prefix = "${c.topic}|"
        val states = told.filter { it.startsWith(prefix) }.flatMap { it.removePrefix(prefix).chunked(2) }.toSet()
        return c.key.removePrefix(prefix).chunked(2).all { it in states }
    }

    /** The state a topic is in now, to see whether a flipping day has settled. */
    fun signature(topic: String, s: Snapshot, zone: ZoneId, now: Long, where: app.betterweather.core.model.Location? = null): String {
        val date = runCatching { LocalDate.parse(topic.substringBefore('|')) }.getOrNull() ?: return ""
        val d = ChangeRules.day(s, date, zone, now, where) ?: return ""
        return when (topic.substringAfter('|')) {
            ChangeKind.RAIN.name -> d.parts.joinToString("") { it.wet.name.take(1) }
            ChangeKind.FROST.name -> ((d.lowC ?: 9.0) <= ChangeRules.FROST_ON).toString()
            ChangeKind.WIND.name -> ((d.gustKmh ?: 0.0) >= ChangeRules.STRONG_GUST_KMH).toString()
            else -> ""
        }
    }

    /** "Today", "Tomorrow" or the weekday. */
    fun dayName(date: LocalDate, today: LocalDate): String = when (date) {
        today -> t("Today")
        today.plusDays(1) -> t("Tomorrow")
        else -> date.dayOfWeek.getDisplayName(TextStyle.FULL, Fmt.locale).replaceFirstChar { it.uppercase(Fmt.locale) }
    }

    private fun wetWord(w: Wet) = when (w) {
        Wet.DRY, Wet.UNSURE -> t("dry")
        Wet.RAIN -> t("rain")
        Wet.SNOW -> t("snow")
        Wet.THUNDER -> t("thunderstorms")
    }

    /** Title of one change, e.g. "Thursday: rain now". */
    fun title(c: Change, today: LocalDate): String {
        val day = dayName(c.date, today)
        return when (c.kind) {
            ChangeKind.RAIN -> {
                val now = c.parts.mapNotNull { p -> c.after.parts.firstOrNull { it.part == p }?.wet }.maxByOrNull { it.ordinal } ?: Wet.DRY
                when {
                    c.worse == false && !now.wet -> t("%s: dry now", day)
                    c.worse == false -> t("%s: only rain now", day)
                    now == Wet.SNOW -> t("%s: snow now", day)
                    now == Wet.THUNDER -> t("%s: thunderstorms now", day)
                    else -> t("%s: rain now", day)
                }
            }
            ChangeKind.FROST -> if (c.worse == true) t("%s: frost now", day) else t("%s: no frost now", day)
            ChangeKind.WIND -> if (c.worse == true) t("%s: strong wind now", day) else t("%s: less wind now", day)
            ChangeKind.TEMP -> {
                val d = (c.after.highC ?: 0.0) - (c.before.highC ?: 0.0)
                val by = Fmt.tempDelta(kotlin.math.abs(d))
                if (d > 0) t("%s: %s warmer", day, by) else t("%s: %s colder", day, by)
            }
            ChangeKind.AMOUNT -> if (c.worse == true) t("%s: more rain now", day) else t("%s: less rain now", day)
        }
    }

    /** The line under the title: what it was, what it is now, and how many sources say so. */
    fun text(c: Change, zone: ZoneId): String {
        val n = c.after.sources
        return when (c.kind) {
            ChangeKind.RAIN -> {
                val changed = c.after.parts.filter { it.part in c.parts }
                val was = c.parts.mapNotNull { p -> c.before.parts.firstOrNull { it.part == p }?.wet }.maxByOrNull { it.ordinal } ?: Wet.DRY
                val wet = changed.filter { it.wet.wet }
                if (wet.isNotEmpty()) {
                    val amount = wet.sumOf { it.rainMm }
                    val sources = wet.maxOf { it.wetSources }
                    t("Yesterday: %s. Now from %s, about %s", wetWord(was), Fmt.time(wet.first().wetFrom ?: wet.first().start, zone), Fmt.rain(amount)) + " · " +
                        t("%s of %s sources agree", sources, n)
                } else {
                    val dry = n - (changed.maxOfOrNull { it.wetSources } ?: 0)
                    t("Yesterday: %s (%s). Now dry", wetWord(was), partWords(c.parts)) + " · " + t("%s of %s sources agree", dry.coerceAtLeast(0), n)
                }
            }
            ChangeKind.FROST -> t("Low now %s instead of %s", Fmt.temp(c.after.lowC), Fmt.temp(c.before.lowC)) +
                if (c.worse == true) " · " + t("ice possible") else ""
            ChangeKind.WIND -> t("Gusts up to %s instead of %s", Fmt.windFromKmh(c.after.gustKmh) + " " + Fmt.windUnit, Fmt.windFromKmh(c.before.gustKmh) + " " + Fmt.windUnit)
            ChangeKind.TEMP -> t("High now %s instead of %s", Fmt.temp(c.after.highC), Fmt.temp(c.before.highC))
            ChangeKind.AMOUNT -> t("About %s instead of %s", Fmt.rain(c.after.rainMm), Fmt.rain(c.before.rainMm))
        }
    }

    private fun partWords(parts: List<DayPart>) = parts.joinToString(", ") { t(it.label) }

    fun single(c: Change, today: LocalDate, zone: ZoneId) = ChangeNote(ChangeNoteType.CHANGE, c.topic, title(c, today), text(c, zone), c.worse, c.date,
        parts = c.after.parts.mapNotNull { a ->
            val b = c.before.parts.firstOrNull { it.part == a.part } ?: return@mapNotNull null
            PartIcons(t(a.part.label), b.condition, a.condition, a.night, a.tempC)
        })

    private fun shakyNote(c: Change, today: LocalDate, zone: ZoneId): ChangeNote {
        val (a, b) = when (c.kind) {
            ChangeKind.RAIN -> t("rain") to t("dry")
            ChangeKind.FROST -> t("frost") to t("no frost")
            else -> t("strong wind") to t("calm")
        }
        return ChangeNote(ChangeNoteType.SHAKY, c.topic, t("%s: the forecast is shaky", dayName(c.date, today)),
            t("It keeps switching between %s and %s. You'll hear again once it settles.", a, b), null, c.date)
    }

    private fun planTime(p: Plan) = "${Fmt.clock(p.fromMin)}–${Fmt.clock(p.untilMin)}"

    fun planSummary(p: Plan, a: PlanLook): String =
        listOfNotNull(planTime(p), app.betterweather.widget.WidgetArt.describe(a.condition), a.tempC?.let { Fmt.temp(it) },
            if (a.wet.wet) t("about %s", Fmt.rain(a.rainMm)) else null).joinToString(" · ")

    private fun planNote(p: Plan, b: PlanLook, a: PlanLook, today: LocalDate): ChangeNote {
        val what = when {
            a.wet.wet && !b.wet.wet -> t("%s now", wetWord(a.wet))
            !a.wet.wet && b.wet.wet -> t("%s now", t("dry"))
            a.wet != b.wet -> t("%s now", wetWord(a.wet))
            (a.tempC ?: 0.0) - (b.tempC ?: 0.0) >= 3 -> t("warmer now")
            (b.tempC ?: 0.0) - (a.tempC ?: 0.0) >= 3 -> t("colder now")
            (a.gustKmh ?: 0.0) >= 50 -> t("windy now")
            else -> t("calmer now")
        }
        val worse = (a.wet.wet && !b.wet.wet) || (a.gustKmh ?: 0.0) > (b.gustKmh ?: 0.0) + 10
        val day = dayName(p.date, today) + " " + p.date.format(DateTimeFormatter.ofPattern("d.M.", Fmt.locale)).let { if (Fmt.locale.language == "de") it else p.date.dayOfMonth.toString() }
        return ChangeNote(ChangeNoteType.PLAN, "plan:${p.id}", "${p.name}: $what",
            "$day, " + planSummary(p, a) + " · " + t("yesterday: %s", app.betterweather.widget.WidgetArt.describe(b.condition) + (b.tempC?.let { ", " + Fmt.temp(it) } ?: "")),
            worse, p.date)
    }
}
