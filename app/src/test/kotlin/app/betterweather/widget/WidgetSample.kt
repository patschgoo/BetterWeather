package app.betterweather.widget

import app.betterweather.core.model.HourlyPoint
import app.betterweather.core.model.SourceForecast
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

/** Nine sources over ten days from Tuesday 15 December 18:00 in Munich: rain on Thursday morning that GEM misses. */
object WidgetSample {
    val zone: ZoneId = ZoneId.of("Europe/Berlin")
    val start: Long = ZonedDateTime.of(2026, 12, 15, 18, 0, 0, 0, zone).toEpochSecond()

    fun forecasts(): List<SourceForecast> {
        val ids = listOf(
            "open-meteo:ecmwf_ifs025" to "ECMWF", "open-meteo:gfs_seamless" to "GFS", "open-meteo:icon_seamless" to "ICON",
            "open-meteo:meteofrance_seamless" to "Météo-France", "open-meteo:ukmo_seamless" to "UK Met Office",
            "open-meteo:gem_seamless" to "GEM", "open-meteo:jma_seamless" to "JMA", "met-norway" to "MET Norway", "bright-sky" to "DWD (Bright Sky)",
        )
        return ids.mapIndexed { k, (id, label) ->
            val off = (k - 4) * 0.35
            val shift = (k % 5) - 2
            SourceForecast(id, label, id.substringBefore(':'), start, (0 until 240).map { h ->
                val local = (18 + h) % 24
                val gem = id.contains("gem")
                val rainy = h - shift in 32..41 && !gem
                HourlyPoint(
                    time = start + h * 3600L,
                    temperatureC = 2.5 + off + 3.5 * sin((local - 9) / 24.0 * 2 * PI),
                    precipitationProbabilityPct = if (id.contains("ecmwf")) null else if (rainy) 70.0 + k else 8.0,
                    precipitationMm = if (rainy) max(0.0, 0.4 + 0.2 * (k + 1) * sin((h - shift - 32) / 9.0 * PI)) else 0.0,
                    windSpeedMs = 4.0 + k * 0.2 + if (rainy) 3.0 else 0.0,
                    windGustMs = 8.0 + k * 0.3 + if (rainy) 4.0 else 0.0,
                    windDirectionDeg = 215.0 + k * 3,
                    cloudCoverPct = if (rainy) 95.0 else 40.0 + 6 * k,
                )
            })
        }
    }

    /** As the widgets would see it on Wednesday at 22:00. */
    fun widget(): WidgetForecast = WidgetForecastBuilder.build("Munich", forecasts(), start + 28 * 3600L, zone)
}
