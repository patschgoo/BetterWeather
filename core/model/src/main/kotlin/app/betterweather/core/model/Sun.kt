package app.betterweather.core.model

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin

/**
 * Where the sun is, worked out on the phone (NOAA's simplified formulas, good to about a minute), so day and night
 * icons follow real sunrise and sunset instead of fixed hours.
 */
object Sun {
    /** Sunrise and sunset are when the sun's centre is this far below the horizon (refraction and the sun's size). */
    private const val HORIZON_DEG = -0.833

    /** The sun's height above the horizon in degrees at [epochSeconds], seen from [latitude], [longitude]. */
    fun elevation(epochSeconds: Long, latitude: Double, longitude: Double): Double {
        val d = epochSeconds / 86_400.0 - 10_957.5 // days since 2000-01-01 12:00 UTC
        val g = Math.toRadians((357.529 + 0.98560028 * d) % 360) // mean anomaly
        val q = (280.459 + 0.98564736 * d) % 360 // mean longitude
        val l = Math.toRadians(q + 1.915 * sin(g) + 0.020 * sin(2 * g)) // ecliptic longitude
        val e = Math.toRadians(23.439 - 0.00000036 * d) // obliquity
        val dec = asin(sin(e) * sin(l))
        val ra = Math.toDegrees(kotlin.math.atan2(cos(e) * sin(l), cos(l)))
        val gmst = (280.46061837 + 360.98564736629 * d) % 360
        val hourAngle = Math.toRadians(gmst + longitude - ra)
        val lat = Math.toRadians(latitude)
        return Math.toDegrees(asin(sin(lat) * sin(dec) + cos(lat) * cos(dec) * cos(hourAngle)))
    }

    fun isNight(epochSeconds: Long, latitude: Double, longitude: Double): Boolean =
        elevation(epochSeconds, latitude, longitude) < HORIZON_DEG

    /** A sunrise or a sunset. */
    data class Event(val time: Long, val sunrise: Boolean)

    /** Sunrises and sunsets in [from, until), to the minute. Empty in polar day or night. */
    fun events(from: Long, until: Long, latitude: Double, longitude: Double): List<Event> =
        crossings(from, until, latitude, longitude, HORIZON_DEG).map { Event(it.first, it.second) }

    /** Times in [from, until) when the sun passes [degrees] (true: rising), to about half a minute. */
    fun crossings(from: Long, until: Long, latitude: Double, longitude: Double, degrees: Double): List<Pair<Long, Boolean>> {
        val out = mutableListOf<Pair<Long, Boolean>>()
        val step = 600L
        val above = { t: Long -> elevation(t, latitude, longitude) >= degrees }
        var t = from
        var up = above(t)
        while (t < until) {
            val next = minOf(t + step, until)
            val nextUp = above(next)
            if (nextUp != up) {
                var lo = t; var hi = next
                while (hi - lo > 30) { val mid = (lo + hi) / 2; if (above(mid) == up) lo = mid else hi = mid }
                out += hi to nextUp
                up = nextUp
            }
            t = next
        }
        return out
    }

    /** Where civil, nautical and astronomical twilight end: the sun this far below the horizon. */
    const val CIVIL_DEG = -6.0
    const val NAUTICAL_DEG = -12.0
    const val ASTRONOMICAL_DEG = -18.0

    /**
     * One day's light, as epoch seconds (null when it doesn't happen that day, as in polar summer or winter):
     * first light (astronomical dawn), light (civil dawn), sunrise, sunset, dark (end of civil dusk) and fully dark
     * (end of astronomical dusk), plus nautical dawn and dusk for completeness. [daylightSeconds] is sunrise to sunset,
     * or the whole day when the sun never sets.
     */
    data class Light(
        val firstLight: Long?, val nauticalDawn: Long?, val light: Long?, val sunrise: Long?,
        val sunset: Long?, val dark: Long?, val nauticalDusk: Long?, val fullyDark: Long?,
        val daylightSeconds: Long,
    )

    /** The light of the local day [startOfDay, startOfDay + [length]), at [latitude], [longitude]. */
    fun light(startOfDay: Long, latitude: Double, longitude: Double, length: Long = 86_400L): Light {
        val end = startOfDay + length
        fun at(deg: Double, rising: Boolean) = crossings(startOfDay, end, latitude, longitude, deg).firstOrNull { it.second == rising }?.first
        val rise = at(HORIZON_DEG, true)
        val set = at(HORIZON_DEG, false)
        val daylight = when {
            rise != null && set != null && set > rise -> set - rise
            rise != null -> end - rise
            set != null -> set - startOfDay
            else -> if (!isNight(startOfDay + length / 2, latitude, longitude)) length else 0L
        }
        return Light(at(ASTRONOMICAL_DEG, true), at(NAUTICAL_DEG, true), at(CIVIL_DEG, true), rise,
            set, at(CIVIL_DEG, false), at(NAUTICAL_DEG, false), at(ASTRONOMICAL_DEG, false), daylight)
    }

    /**
     * How dark it is at [epochSeconds]: 0 in daylight, rising through the three twilights to 1 once the sun is 18°
     * below the horizon. For shading hours.
     */
    fun darkness(epochSeconds: Long, latitude: Double, longitude: Double): Float {
        val e = elevation(epochSeconds, latitude, longitude)
        return ((HORIZON_DEG - e) / (HORIZON_DEG - ASTRONOMICAL_DEG)).toFloat().coerceIn(0f, 1f)
    }
}
