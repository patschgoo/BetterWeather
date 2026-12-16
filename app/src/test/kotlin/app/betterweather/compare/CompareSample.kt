package app.betterweather.compare

import app.betterweather.core.consensus.Consensus
import app.betterweather.core.model.HourlyPoint
import app.betterweather.core.model.Location
import app.betterweather.core.model.SourceForecast
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

/** Nine sources over Munich from Tuesday 18:00, with rain on Thursday that GEM misses. Shared by the render tests. */
object CompareSample {
    val zone = ZoneId.of("Europe/Berlin")
    val start = ZonedDateTime.of(2026, 12, 15, 18, 0, 0, 0, zone).toEpochSecond()

    fun sample(): List<SourceForecast> {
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
                    precipitationMm = if (rainy) max(0.0, 0.4 + 0.2 * (k + 1) * sin((h - shift - 32) / 9.0 * PI)) else if (gem && h in 34..35) 0.05 else 0.0,
                    windSpeedMs = 2.0 + k * 0.2 + if (rainy) 2.0 else 0.0,
                    cloudCoverPct = if (rainy) 95.0 else 40.0 + 6 * k,
                )
            })
        }
    }

    val consensus = Consensus()
    val days = consensus.daily(sample(), zone)
    val flags = consensus.disagreements(days, LocalDate.of(2026, 12, 15))

    fun state(span: Span, selected: String? = null, openDay: LocalDate? = null) = CompareUiState(
        location = Location("Munich", 48.1372, 11.5761, "DE"),
        loading = false,
        hourly = CompareBuilder.hourly(sample(), start + 240),
        daily = CompareBuilder.daily(sample(), zone, LocalDate.of(2026, 12, 15)),
        updatedAt = start + 120, sourceCount = 9, span = span, selected = selected, zone = zone,
        days = days, flags = flags, openDay = openDay,
    )

}
