package app.betterweather.core.model

import kotlinx.serialization.Serializable

/** A small, source-independent set of sky conditions, used for icons and the widget. */
@Serializable
enum class Condition {
    CLEAR,
    PARTLY_CLOUDY,
    CLOUDY,
    FOG,
    DRIZZLE,
    RAIN,
    HEAVY_RAIN,
    SLEET,
    SNOW,
    SHOWERS,
    THUNDERSTORM;

    companion object {
        /** Maps a WMO weather interpretation code (as used by Open-Meteo) to a [Condition]. */
        fun fromWmo(code: Int?): Condition? = when (code) {
            null -> null
            0, 1 -> CLEAR
            2 -> PARTLY_CLOUDY
            3 -> CLOUDY
            45, 48 -> FOG
            51, 53, 55 -> DRIZZLE
            56, 57, 66, 67 -> SLEET
            61, 63 -> RAIN
            65 -> HEAVY_RAIN
            71, 73, 75, 77, 85, 86 -> SNOW
            80, 81, 82 -> SHOWERS
            95, 96, 99 -> THUNDERSTORM
            else -> null
        }
    }
}
