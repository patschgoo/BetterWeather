package app.betterweather.widget

import app.betterweather.core.consensus.Consensus
import app.betterweather.core.consensus.HourPoints
import app.betterweather.core.model.Condition
import app.betterweather.core.model.SourceForecast
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/** Which sky a widget shows behind its content (when its background is "Sky"). */
enum class Sky { NIGHT, DAY, RAIN }

/** One hour of the consensus, for the widgets' curves and rain bars. */
data class WidgetHour(
    val time: Long,
    val tempMedian: Double?,
    val tempLow: Double?,
    val tempHigh: Double?,
    val rainMedian: Double,
    /** How many sources expect at least 0.1 mm in this hour. */
    val wetSources: Int,
    /** Median wind and gusts in km/h, and the direction the wind comes from (average of the sources' wind vectors). */
    val windKmh: Double? = null,
    val gustKmh: Double? = null,
    val windFromDeg: Double? = null,
)

/** "Night", "Morning", "Noon", "Evening" with a representative temperature and condition. */
data class DayPart(val name: String, val time: Long, val tempC: Double?, val condition: Condition, val night: Boolean)

/** One day for the 5-day row: medians of the sources' highs and lows, and whether they agree. */
data class WidgetDay(val date: LocalDate, val highC: Double?, val lowC: Double?, val rainMm: Double?, val condition: Condition, val agree: Boolean)

/** Everything the widgets draw, computed once per update from all sources. */
data class WidgetForecast(
    val place: String,
    val updatedAt: Long,
    val sourceCount: Int,
    val tempNow: Double?,
    val conditionNow: Condition,
    val nightNow: Boolean,
    val highToday: Double?,
    val lowToday: Double?,
    /** Sources whose temperature now is within 2 °C of the median and who agree with the median on rain in the next 12 hours. */
    val agreeNow: Int,
    /** First hour in the next 12 when the median expects rain, or null. */
    val rainStart: Long?,
    /** End of that rain spell (start of the first dry hour), or null. */
    val rainEnd: Long?,
    /** Most sources expecting rain in any one hour of that spell; without one, of the next 12 hours. */
    val rainSources: Int,
    val hours: List<WidgetHour>,
    val parts: List<DayPart>,
    val days: List<WidgetDay>,
    val zone: ZoneId,
    /** True when the widget shows where the person is (drawn with an arrow before the name). */
    val followsYou: Boolean = false,
    /** The widget this copy is drawn for, so tapping its place name opens that widget's place menu. */
    val widgetId: Int = 0,
    /** An official warning is in force or coming (DWD, Germany only): a small ⚠ after the place name. */
    val warning: Boolean = false,
    /** What changed since yesterday, for the changes widget; null before the app has a forecast from 24 hours ago. */
    val changes: app.betterweather.changes.ChangeView? = null,
) {
    val windNow: Double? get() = hours.firstOrNull()?.windKmh
    val gustNow: Double? get() = hours.firstOrNull()?.gustKmh
    val windFromNow: Double? get() = hours.firstOrNull()?.windFromDeg

    val sky: Sky get() = when {
        conditionNow.isWet() -> Sky.RAIN
        nightNow -> Sky.NIGHT
        else -> Sky.DAY
    }
}

internal fun Condition.isWet() = this in setOf(Condition.DRIZZLE, Condition.RAIN, Condition.HEAVY_RAIN, Condition.SLEET, Condition.SNOW, Condition.SHOWERS, Condition.THUNDERSTORM)

/** Builds a [WidgetForecast]. Pure, unit tested. */
object WidgetForecastBuilder {
    private const val WET_MM = 0.1
    private const val AGREE_TEMP_C = 2.0

    /** Average wind direction as a vector sum, so 350° and 10° give 0°; null when no source has one. */
    internal fun windFrom(points: List<app.betterweather.core.model.HourlyPoint>): Double? {
        var u = 0.0; var v = 0.0; var n = 0
        points.forEach { p ->
            val s = p.windSpeedMs ?: return@forEach
            val d = p.windDirectionDeg ?: return@forEach
            u += s * kotlin.math.sin(Math.toRadians(d)); v += s * kotlin.math.cos(Math.toRadians(d)); n++
        }
        if (n == 0 || (u == 0.0 && v == 0.0)) return null
        return (Math.toDegrees(kotlin.math.atan2(u, v)) + 360) % 360
    }

    fun build(
        place: String,
        forecasts: List<SourceForecast>,
        now: Long,
        zone: ZoneId,
        updatedAt: Long = forecasts.maxOfOrNull { it.fetchedAt } ?: now,
        consensus: Consensus = Consensus(),
        /** The place's coordinates, for real sunrise and sunset; without them night is 17:00 to 08:00. */
        where: app.betterweather.core.model.Location? = null,
    ): WidgetForecast {
        val hourStart = now - Math.floorMod(now, 3600L)
        val atHour = HourPoints.index(forecasts)
        fun at(t: Long) = atHour(t)

        val hours = (0 until 24).map { i ->
            val t = hourStart + i * 3600L
            val hp = at(t)
            val pts = hp.points
            val temp = hp.stat { it.temperatureC }
            val rain = hp.stat { it.precipitationMm }
            val wind = hp.stat { it.windSpeedMs }
            val gust = hp.stat { it.windGustMs }
            WidgetHour(t, temp?.median, temp?.bandLow, temp?.bandHigh, rain?.median ?: 0.0,
                pts.count { (it.precipitationMm ?: 0.0) >= WET_MM },
                windKmh = wind?.median?.times(3.6), gustKmh = gust?.median?.times(3.6), windFromDeg = windFrom(pts))
        }
        val next12 = hours.take(12)
        val startIdx = next12.indexOfFirst { it.rainMedian >= WET_MM }
        val rainStart = if (startIdx >= 0) next12[startIdx].time else null
        val rainEnd = if (startIdx >= 0) hours.drop(startIdx).firstOrNull { it.rainMedian < WET_MM }?.time else null
        val medianWet = startIdx >= 0

        // Agreement now: close on temperature and same yes/no on rain over the next 12 hours.
        val tempMedian = hours[0].tempMedian
        val agree = forecasts.count { f ->
            val p = f.hourly.firstOrNull { it.time == hourStart } ?: return@count false
            val t = p.temperatureC ?: return@count false
            val rain = f.hourly.filter { it.time in hourStart until hourStart + 12 * 3600 }.mapNotNull { it.precipitationMm }
            // A source without rain amounts for these hours is judged on temperature alone, not counted as "dry".
            val rainAgrees = rain.isEmpty() || rain.any { it >= WET_MM } == medianWet
            tempMedian != null && abs(t - tempMedian) <= AGREE_TEMP_C && rainAgrees
        }

        val today = Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
        val daily = consensus.daily(forecasts, zone)
        val flags = consensus.disagreements(daily, today).map { it.date }.toSet()
        val todayStats = daily.firstOrNull { it.date == today }

        val days = daily.filter { it.date.isAfter(today) }.take(5).map { d ->
            WidgetDay(d.date, d.high?.median, d.low?.median, d.rain?.median,
                dayCondition(::at, d.date, zone, d.rain?.median?.let { it >= 1.0 } ?: false), d.date !in flags)
        }

        return WidgetForecast(
            place = place,
            updatedAt = updatedAt,
            sourceCount = forecasts.size,
            tempNow = tempMedian,
            conditionNow = conditionAt(at(hourStart), hours[0].rainMedian >= WET_MM),
            nightNow = isNight(hourStart, zone, where),
            highToday = todayStats?.high?.median,
            lowToday = todayStats?.low?.median,
            agreeNow = agree,
            rainStart = rainStart,
            rainEnd = rainEnd,
            rainSources = next12.filter { rainStart == null || (it.time >= rainStart && (rainEnd == null || it.time < rainEnd)) }.maxOfOrNull { it.wetSources } ?: 0,
            hours = hours,
            parts = parts(hourStart, zone, where, ::at),
            days = days,
            zone = zone,
        )
    }

    /** Night 00–06, morning 06–12, noon 12–18, evening 18–24; the next four, starting with the current one. */
    private fun parts(hourStart: Long, zone: ZoneId, where: app.betterweather.core.model.Location?, at: (Long) -> HourPoints): List<DayPart> {
        val names = listOf("Night" to 3, "Morning" to 9, "Noon" to 14, "Evening" to 20)
        val local = Instant.ofEpochSecond(hourStart).atZone(zone)
        var index = local.hour / 6
        var date = local.toLocalDate()
        return (0 until 4).map {
            val (name, hour) = names[index]
            val t = date.atTime(hour, 0).atZone(zone).toEpochSecond().let { t -> if (t < hourStart) hourStart else t - Math.floorMod(t, 3600L) }
            val hp = at(t)
            val temp = hp.stat { p -> p.temperatureC }
            val wet = (hp.stat { p -> p.precipitationMm }?.median ?: 0.0) >= WET_MM
            val part = DayPart(name, t, temp?.median, conditionAt(hp, wet), isNight(t, zone, where))
            index += 1
            if (index == 4) { index = 0; date = date.plusDays(1) }
            part
        }
    }

    /**
     * One picture for a whole day: on a dry day the sky at 13:00, on a wet one what falls in most of its wet hours, so
     * a day with snow in the evening shows snow and not rain.
     */
    internal fun dayCondition(at: (Long) -> HourPoints, date: LocalDate, zone: ZoneId, wet: Boolean): Condition {
        val noon = date.atTime(13, 0).atZone(zone).toEpochSecond().let { it - Math.floorMod(it, 3600L) }
        if (wet) {
            val start = date.atStartOfDay(zone).toEpochSecond().let { it + Math.floorMod(-it, 3600L) }
            val end = date.plusDays(1).atStartOfDay(zone).toEpochSecond()
            val falling = (start until end step 3600L).map(at).filter { (it.stat { p -> p.precipitationMm }?.median ?: 0.0) >= WET_MM }
                .groupingBy { conditionAt(it, wet = true) }.eachCount()
            falling.maxByOrNull { it.value }?.let { return it.key }
        }
        return conditionAt(at(noon), wet)
    }

    /** The most common condition among sources; when they give none, derived from rain and cloud. */
    internal fun conditionAt(points: List<app.betterweather.core.model.HourlyPoint>, wet: Boolean): Condition =
        conditionAt(HourPoints(points, points.map { 1.0 }), wet)

    /** The condition most sources give, a local model's vote counting more; when they give none, from rain and cloud. */
    internal fun conditionAt(at: HourPoints, wet: Boolean): Condition {
        val points = at.points
        val votes = LinkedHashMap<Condition, Double>()
        points.forEachIndexed { i, p -> p.condition?.let { votes[it] = (votes[it] ?: 0.0) + at.weights[i] } }
        if (votes.isNotEmpty()) {
            val mode = votes.maxByOrNull { it.value }!!.key
            // Never show a dry icon when the median expects rain, or rain when it doesn't.
            if (wet == mode.isWet()) return mode
        }
        if (wet) {
            // The sources that do see something falling decide what; without any, the temperature does.
            votes.filterKeys { it.isWet() }.maxByOrNull { it.value }?.let { return it.key }
            val temp = at.stat { it.temperatureC }?.median
            return if (temp != null && temp <= 0.0) Condition.SNOW else Condition.RAIN
        }
        val cloud = at.stat { it.cloudCoverPct }?.median ?: return Condition.PARTLY_CLOUDY
        return when {
            cloud < 25 -> Condition.CLEAR
            cloud < 75 -> Condition.PARTLY_CLOUDY
            else -> Condition.CLOUDY
        }
    }

    /** Night from real sunset to sunrise at [where]; without a place, fixed hours (17:00 to 08:00). */
    fun isNight(time: Long, zone: ZoneId, where: app.betterweather.core.model.Location? = null): Boolean {
        if (where != null) return app.betterweather.core.model.Sun.isNight(time, where.latitude, where.longitude)
        val h = Instant.ofEpochSecond(time).atZone(zone).hour
        return h >= 17 || h < 8
    }
}
