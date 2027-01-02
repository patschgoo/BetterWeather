package app.betterweather.changes

import app.betterweather.core.consensus.HourPoints
import app.betterweather.core.model.Condition
import app.betterweather.core.model.SourceForecast
import app.betterweather.widget.WidgetForecastBuilder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/** One hour of the consensus as it was forecast at some moment: what the "yesterday" side of a change is made of. */
data class SnapHour(
    val time: Long,
    val tempC: Double?,
    /** Median rain in the hour, mm. */
    val rainMm: Double,
    val condition: Condition,
    /** How many sources expect at least 0.1 mm in the hour. */
    val wetSources: Int,
    /** Median gust in km/h; the wind × 1.4 where no source gives gusts. */
    val gustKmh: Double?,
)

/** The consensus forecast for one place as it stood at [takenAt]. */
data class Snapshot(val takenAt: Long, val sources: Int, val hours: List<SnapHour>) {
    private val byTime by lazy { hours.associateBy { it.time } }
    fun at(time: Long): SnapHour? = byTime[time]
}

/** What counts as a change (the person's pick 1B is the default). */
enum class ChangeLevel { RAIN_SNOW, WEATHER, EVERYTHING }

/** A day part watched for rain: morning, noon, afternoon and evening; [from] until [until] local hours. */
enum class DayPart(val label: String, val from: Int, val until: Int) {
    MORNING("Morning", 6, 11), NOON("Noon", 11, 14), AFTERNOON("Afternoon", 14, 18), EVENING("Evening", 18, 23),
}

/** Rain in a day part: dry, wet (and what kind), or in between (counts for neither side). */
enum class Wet { DRY, UNSURE, RAIN, SNOW, THUNDER;
    val wet: Boolean get() = this == RAIN || this == SNOW || this == THUNDER
}

/** One day part as forecast at one moment. */
data class PartLook(val part: DayPart, val start: Long, val wet: Wet, val rainMm: Double, val tempC: Double?, val condition: Condition,
                    val night: Boolean, val wetSources: Int,
                    /** The first hour with rain in this part, or null. */
                    val wetFrom: Long? = null)

/** One day as forecast at one moment, from the hours of a [Snapshot]. */
data class DayLook(
    val date: LocalDate,
    val parts: List<PartLook>,
    val lowC: Double?, val lowAt: Long?,
    val highC: Double?,
    val gustKmh: Double?, val gustAt: Long?,
    val rainMm: Double,
    val sources: Int,
    /** The first hour of the day (from now on) with rain, night hours before the first part included. */
    val firstWet: Long? = null,
)

enum class ChangeKind { RAIN, FROST, WIND, TEMP, AMOUNT }

/**
 * One change between yesterday's forecast and today's for one day. [worse] is null when it is neither (a few degrees
 * warmer). [startsAt] is the first hour it touches: changes in the next 12 hours come right away, others in the evening.
 */
data class Change(
    val date: LocalDate,
    val kind: ChangeKind,
    val worse: Boolean?,
    val before: DayLook,
    val after: DayLook,
    val startsAt: Long,
    /** The parts whose rain changed (kind RAIN), in day order. */
    val parts: List<DayPart> = emptyList(),
) {
    /** Same change, same new state: told once. A different new state for the same day is a new change. */
    val key: String get() = "$date|$kind|" + when (kind) {
        ChangeKind.RAIN -> parts.joinToString("") { p -> p.ordinal.toString() + (after.parts.firstOrNull { it.part == p }?.wet?.name?.first() ?: '?') }
        ChangeKind.FROST, ChangeKind.WIND -> if (worse == true) "on" else "off"
        ChangeKind.TEMP -> ((after.highC ?: 0.0) / 5).toInt().toString()
        ChangeKind.AMOUNT -> if (worse == true) "more" else "less"
    }

    /** What the change is about, for noticing a day that flips back and forth. */
    val topic: String get() = "$date|$kind"
}

/** A time window to watch closely, set in Settings: every change for it counts, also small ones. */
data class Plan(val id: String, val name: String, val date: LocalDate, val fromMin: Int, val untilMin: Int)

/** A plan's window as forecast at one moment. */
data class PlanLook(val wet: Wet, val rainMm: Double, val tempC: Double?, val gustKmh: Double?, val condition: Condition, val wetSources: Int, val sources: Int)

/** Builds snapshots and finds changes. Pure, unit tested. */
object ChangeRules {
    const val WET_HOUR_MM = 0.1
    /** A part counts as wet from this much rain (sum of hourly medians), and as dry below [DRY_MM]; in between it is unsure. */
    const val WET_MM = 0.5
    const val DRY_MM = 0.1
    const val FROST_ON = 0.0
    const val FROST_OFF = 1.0
    const val STRONG_GUST_KMH = 60.0
    const val CALM_GUST_KMH = 45.0
    const val TEMP_JUMP = 5.0
    /** Changes starting within this many hours come right away; later ones wait for the evening note. */
    const val SOON_HOURS = 12

    /** The consensus hour by hour, from local midnight today to the end of the day [days] days later. */
    fun snapshot(forecasts: List<SourceForecast>, now: Long, zone: ZoneId, days: Int = 8): Snapshot {
        val at = HourPoints.index(forecasts)
        val start = Instant.ofEpochSecond(now).atZone(zone).toLocalDate().atStartOfDay(zone).toEpochSecond()
            .let { it + Math.floorMod(-it, 3600L) } // Forecast hours are whole UTC hours; in India midnight is at half past.
        val end = Instant.ofEpochSecond(now).atZone(zone).toLocalDate().plusDays(days.toLong()).atStartOfDay(zone).toEpochSecond()
        val hours = ArrayList<SnapHour>()
        var t = start
        while (t < end) {
            val hp = at(t)
            if (hp.points.isNotEmpty()) {
                val temp = hp.stat { it.temperatureC }?.median
                val rain = hp.stat { it.precipitationMm }?.median ?: 0.0
                val gust = hp.stat { it.windGustMs }?.median?.times(3.6) ?: hp.stat { it.windSpeedMs }?.median?.times(3.6 * 1.4)
                hours += SnapHour(t, temp, rain, WidgetForecastBuilder.conditionAt(hp, rain >= WET_HOUR_MM),
                    hp.points.count { (it.precipitationMm ?: 0.0) >= WET_HOUR_MM }, gust)
            }
            t += 3600
        }
        return Snapshot(now, forecasts.size, hours)
    }

    /** One day of a snapshot, only from [from] on (earlier parts of today are over), or null when it has no hours then. */
    fun day(s: Snapshot, date: LocalDate, zone: ZoneId, from: Long, where: app.betterweather.core.model.Location? = null): DayLook? {
        val start = date.atStartOfDay(zone).toEpochSecond()
        val end = date.plusDays(1).atStartOfDay(zone).toEpochSecond()
        val hours = s.hours.filter { it.time in start until end && it.time + 3600 > from }
        if (hours.isEmpty()) return null
        val parts = DayPart.entries.mapNotNull { p ->
            val ps = date.atTime(p.from, 0).atZone(zone).toEpochSecond()
            val pe = date.atTime(p.until, 0).atZone(zone).toEpochSecond()
            val hs = hours.filter { it.time in ps until pe }
            if (hs.isEmpty() || pe <= from) null
            else {
                val mid = hs[hs.size / 2]
                PartLook(p, maxOf(ps, hs.first().time), wetOf(hs), hs.sumOf { it.rainMm }, mid.tempC,
                    if (hs.any { it.rainMm >= WET_HOUR_MM }) hs.filter { it.rainMm >= WET_HOUR_MM }.groupingBy { it.condition }.eachCount().maxBy { it.value }.key else mid.condition,
                    WidgetForecastBuilder.isNight(mid.time, zone, where), hs.maxOf { it.wetSources }, hs.firstOrNull { it.rainMm >= WET_HOUR_MM }?.time)
            }
        }
        val low = hours.filter { it.tempC != null }.minByOrNull { it.tempC!! }
        val high = hours.mapNotNull { it.tempC }.maxOrNull()
        val gust = hours.filter { it.gustKmh != null }.maxByOrNull { it.gustKmh!! }
        return DayLook(date, parts, low?.tempC, low?.time, high, gust?.gustKmh, gust?.time, hours.sumOf { it.rainMm }, s.sources,
            hours.firstOrNull { it.rainMm >= WET_HOUR_MM }?.time)
    }

    private fun wetOf(hs: List<SnapHour>): Wet {
        val sum = hs.sumOf { it.rainMm }
        if (sum < DRY_MM) return Wet.DRY
        if (sum < WET_MM) return Wet.UNSURE
        val wetHours = hs.filter { it.rainMm >= WET_HOUR_MM }
        return when {
            wetHours.any { it.condition == Condition.THUNDERSTORM } -> Wet.THUNDER
            wetHours.count { it.condition == Condition.SNOW || it.condition == Condition.SLEET } * 2 > wetHours.size -> Wet.SNOW
            else -> Wet.RAIN
        }
    }

    /** How bad a part's rain is, for "worse" or "better": dry, rain, snow, thunder. */
    private fun rank(w: Wet, level: ChangeLevel) = when (w) {
        Wet.DRY, Wet.UNSURE -> 0
        Wet.RAIN -> 1
        Wet.SNOW -> 2
        Wet.THUNDER -> if (level == ChangeLevel.RAIN_SNOW) 1 else 3
    }

    /**
     * The changes from [before] to [after] for the days from today on: [days] days in all, today included. Past the
     * third day only whole days turning wet or dry count, since forecasts that far out move a lot.
     */
    fun changes(before: Snapshot, after: Snapshot, now: Long, zone: ZoneId, level: ChangeLevel = ChangeLevel.WEATHER, days: Int = 3,
                where: app.betterweather.core.model.Location? = null): List<Change> {
        val today = Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
        val out = ArrayList<Change>()
        for (i in 0 until days) {
            val date = today.plusDays(i.toLong())
            val b = day(before, date, zone, now, where) ?: continue
            val a = day(after, date, zone, now, where) ?: continue
            if (i >= 3) { wholeDay(b, a)?.let { out += it }; continue }
            rain(b, a, level)?.let { out += it }
            if (level != ChangeLevel.RAIN_SNOW) {
                frost(b, a)?.let { out += it }
                wind(b, a)?.let { out += it }
            }
            if (level == ChangeLevel.EVERYTHING) {
                temp(b, a)?.let { out += it }
                amount(b, a)?.let { out += it }
            }
        }
        return out
    }

    private fun rain(b: DayLook, a: DayLook, level: ChangeLevel): Change? {
        val changed = ArrayList<DayPart>()
        var worse = 0; var better = 0
        a.parts.forEach { pa ->
            val pb = b.parts.firstOrNull { it.part == pa.part } ?: return@forEach
            if (pa.wet == Wet.UNSURE || pb.wet == Wet.UNSURE) return@forEach
            val rb = rank(pb.wet, level); val ra = rank(pa.wet, level)
            if (ra == rb) return@forEach
            changed += pa.part
            if (ra > rb) worse++ else better++
        }
        if (changed.isEmpty()) return null
        val first = a.parts.first { it.part == changed.first() }
        // Rain in the night hours before the first part belongs to it: "from 02:00", not "from 06:00".
        val early = a.firstWet?.takeIf { first == a.parts.first() && first.wetFrom != null && it < first.start }
        return Change(a.date, ChangeKind.RAIN, worse >= better, b, a, early ?: first.wetFrom ?: first.start, changed)
    }

    private fun wholeDay(b: DayLook, a: DayLook): Change? {
        val wb = b.rainMm >= 1.0; val wa = a.rainMm >= 1.0
        val db = b.rainMm < 0.2; val da = a.rainMm < 0.2
        if (!((db && wa) || (wb && da))) return null
        val parts = a.parts.filter { p -> (b.parts.firstOrNull { it.part == p.part }?.wet?.wet ?: false) != p.wet.wet }.map { it.part }
        return Change(a.date, ChangeKind.RAIN, wa, b, a, a.parts.firstOrNull()?.start ?: 0L, parts.ifEmpty { a.parts.map { it.part } })
    }

    private fun frost(b: DayLook, a: DayLook): Change? {
        val lb = b.lowC ?: return null; val la = a.lowC ?: return null
        return when {
            lb >= FROST_OFF && la <= FROST_ON -> Change(a.date, ChangeKind.FROST, true, b, a, a.lowAt ?: 0L)
            lb <= FROST_ON && la >= FROST_OFF -> Change(a.date, ChangeKind.FROST, false, b, a, a.lowAt ?: 0L)
            else -> null
        }
    }

    private fun wind(b: DayLook, a: DayLook): Change? {
        val gb = b.gustKmh ?: return null; val ga = a.gustKmh ?: return null
        return when {
            gb < CALM_GUST_KMH && ga >= STRONG_GUST_KMH -> Change(a.date, ChangeKind.WIND, true, b, a, a.gustAt ?: 0L)
            gb >= STRONG_GUST_KMH && ga < CALM_GUST_KMH -> Change(a.date, ChangeKind.WIND, false, b, a, b.gustAt ?: 0L)
            else -> null
        }
    }

    private fun temp(b: DayLook, a: DayLook): Change? {
        val hb = b.highC ?: return null; val ha = a.highC ?: return null
        if (abs(ha - hb) < TEMP_JUMP) return null
        return Change(a.date, ChangeKind.TEMP, null, b, a, a.parts.firstOrNull()?.start ?: 0L)
    }

    private fun amount(b: DayLook, a: DayLook): Change? {
        if (b.rainMm < 1.0 || a.rainMm < 1.0) return null
        return when {
            a.rainMm >= 2 * b.rainMm && a.rainMm >= 3.0 -> Change(a.date, ChangeKind.AMOUNT, true, b, a, a.parts.firstOrNull { it.wet.wet }?.start ?: 0L)
            b.rainMm >= 2 * a.rainMm && b.rainMm >= 3.0 -> Change(a.date, ChangeKind.AMOUNT, false, b, a, a.parts.firstOrNull()?.start ?: 0L)
            else -> null
        }
    }

    /** The snapshot to compare with: the last one taken at least 24 hours ago, or one from 20 hours ago if none is that old. */
    fun baseline(snaps: List<Snapshot>, now: Long, hoursBack: Int = 24): Snapshot? {
        val target = now - hoursBack * 3600L
        return snaps.filter { it.takenAt <= target }.maxByOrNull { it.takenAt }
            ?: snaps.filter { it.takenAt <= now - (hoursBack - 4) * 3600L }.minByOrNull { it.takenAt }
    }

    /** A plan's window in a snapshot, or null when the snapshot has none of its hours. */
    fun plan(s: Snapshot, p: Plan, zone: ZoneId): PlanLook? {
        val start = p.date.atStartOfDay(zone).toEpochSecond() + p.fromMin * 60L
        val end = p.date.atStartOfDay(zone).toEpochSecond() + p.untilMin * 60L
        val hs = s.hours.filter { it.time + 3600 > start && it.time < end }
        if (hs.isEmpty()) return null
        val sum = hs.sumOf { it.rainMm }
        val wet = when {
            sum < DRY_MM -> Wet.DRY
            sum < 0.3 -> Wet.UNSURE
            else -> wetOf(hs).let { if (it == Wet.UNSURE) Wet.RAIN else it }
        }
        val temps = hs.mapNotNull { it.tempC }
        val cond = if (wet.wet) hs.filter { it.rainMm >= WET_HOUR_MM }.groupingBy { it.condition }.eachCount().maxByOrNull { it.value }?.key ?: Condition.RAIN
            else hs[hs.size / 2].condition
        return PlanLook(wet, sum, temps.takeIf { it.isNotEmpty() }?.average(), hs.mapNotNull { it.gustKmh }.maxOrNull(), cond,
            hs.maxOf { it.wetSources }, s.sources)
    }

    /** What changed for a plan, small changes included: rain coming or going, 3 degrees, wind turning strong or calm. */
    fun planChange(b: PlanLook, a: PlanLook): List<String> = buildList {
        if (b.wet != Wet.UNSURE && a.wet != Wet.UNSURE && rank(b.wet, ChangeLevel.WEATHER) != rank(a.wet, ChangeLevel.WEATHER)) add("wet:${a.wet}")
        val tb = b.tempC; val ta = a.tempC
        if (tb != null && ta != null && abs(ta - tb) >= 3.0) add("temp:${(ta / 3).toInt()}")
        val gb = b.gustKmh; val ga = a.gustKmh
        if (gb != null && ga != null && ((gb < 40 && ga >= 50) || (gb >= 50 && ga < 40))) add("wind:${ga >= 50}")
    }
}
