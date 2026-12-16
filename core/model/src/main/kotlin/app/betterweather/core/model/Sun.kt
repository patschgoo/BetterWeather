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
    fun events(from: Long, until: Long, latitude: Double, longitude: Double): List<Event> {
        val out = mutableListOf<Event>()
        val step = 600L
        var t = from
        var up = !isNight(t, latitude, longitude)
        while (t < until) {
            val next = minOf(t + step, until)
            val nextUp = !isNight(next, latitude, longitude)
            if (nextUp != up) {
                var lo = t; var hi = next
                while (hi - lo > 30) { val mid = (lo + hi) / 2; if (!isNight(mid, latitude, longitude) == up) lo = mid else hi = mid }
                out += Event(hi, sunrise = nextUp)
                up = nextUp
            }
            t = next
        }
        return out
    }
}
