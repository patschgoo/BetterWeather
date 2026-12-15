package app.betterweather.core.model

import kotlinx.serialization.Serializable

@Serializable enum class TemperatureUnit { CELSIUS, FAHRENHEIT }
@Serializable enum class PrecipitationUnit { MILLIMETRES, INCHES }
@Serializable enum class WindUnit { METRES_PER_SECOND, KILOMETRES_PER_HOUR, MILES_PER_HOUR, KNOTS, BEAUFORT }

@Serializable
data class UnitPreferences(
    val temperature: TemperatureUnit = TemperatureUnit.CELSIUS,
    val precipitation: PrecipitationUnit = PrecipitationUnit.MILLIMETRES,
    val wind: WindUnit = WindUnit.KILOMETRES_PER_HOUR,
)

/** Conversions from internal units. Only used when displaying; maths always runs in internal units. */
object Units {
    fun temperature(celsius: Double, unit: TemperatureUnit): Double = when (unit) {
        TemperatureUnit.CELSIUS -> celsius
        TemperatureUnit.FAHRENHEIT -> celsius * 9.0 / 5.0 + 32.0
    }

    fun precipitation(mm: Double, unit: PrecipitationUnit): Double = when (unit) {
        PrecipitationUnit.MILLIMETRES -> mm
        PrecipitationUnit.INCHES -> mm / 25.4
    }

    fun wind(ms: Double, unit: WindUnit): Double = when (unit) {
        WindUnit.METRES_PER_SECOND -> ms
        WindUnit.KILOMETRES_PER_HOUR -> ms * 3.6
        WindUnit.MILES_PER_HOUR -> ms * 3600.0 / 1609.344
        WindUnit.KNOTS -> ms * 3600.0 / 1852.0
        WindUnit.BEAUFORT -> beaufort(ms).toDouble()
    }

    /** Beaufort number for a wind speed in m/s, using the WMO upper limits of each force. */
    fun beaufort(ms: Double): Int {
        val limits = doubleArrayOf(0.5, 1.5, 3.3, 5.5, 7.9, 10.7, 13.8, 17.1, 20.7, 24.4, 28.4, 32.6)
        val i = limits.indexOfFirst { ms < it }
        return if (i == -1) 12 else i
    }

    /** Converts km/h (as some APIs return) to internal m/s. */
    fun kmhToMs(kmh: Double): Double = kmh / 3.6

    /** 16-point compass name for a meteorological wind direction. */
    fun compass(degrees: Double): String {
        val names = arrayOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
        val normalized = ((degrees % 360.0) + 360.0) % 360.0
        return names[((normalized + 11.25) / 22.5).toInt() % 16]
    }
}
