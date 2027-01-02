package app.betterweather.map

import app.betterweather.core.data.maps.ForecastGrid
import app.betterweather.core.data.maps.GeoQuad
import app.betterweather.core.data.maps.LatLon
import app.betterweather.core.data.maps.Radar
import app.betterweather.core.data.maps.RadarFrame
import app.betterweather.core.model.Location
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.exp
import kotlin.math.sin

/** Munich on Tuesday 22:05: a rain band coming in from the west, south-west wind. */
object MapSample {
    val zone: ZoneId = ZoneId.of("Europe/Berlin")
    val now: Long = ZonedDateTime.of(2026, 12, 15, 22, 5, 0, 0, zone).toEpochSecond()
    val munich = Location("Munich", 48.1372, 11.5761, "DE")

    fun radar(): Radar {
        val n = 120
        val frames = (0 until 25).map { k ->
            val t = now - 3600 + k * 300L
            val shift = k * 0.8
            RadarFrame(t, n, n, IntArray(n * n) { i ->
                val x = i % n; val y = i / n
                val band = exp(-((x - 18 - shift - 6 * sin(y / 9.0)) / 9.0).let { it * it })
                (band * 60 * (0.6 + 0.4 * sin(y / 5.0 + x / 7.0))).toInt().coerceAtLeast(0)
            })
        }
        return Radar(frames, GeoQuad(LatLon(49.5, 9.5), LatLon(49.4, 13.6), LatLon(46.8, 13.4), LatLon(46.9, 9.7)))
    }

    fun grid(): ForecastGrid {
        val rows = 7; val cols = 7
        val lats = DoubleArray(rows) { 49.64 - 3.0 * it / (rows - 1) }
        val lons = DoubleArray(cols) { 9.38 + 4.4 * it / (cols - 1) }
        val times = (0 until 50).map { now - now % 3600 - 3600 + it * 3600L }
        fun field(f: (Int, Int, Int) -> Double) = times.indices.map { h -> DoubleArray(rows * cols) { f(h, it / cols, it % cols) } }
        return ForecastGrid(
            times, lats, lons,
            temperatureC = field { h, r, c -> 3 + 0.9 * (3 - r) + sin(c / 2.0) - (if (r >= 5) (r - 4) * 2.5 else 0.0) + 2 * sin((h - 14) / 24.0 * 6.28) },
            rainMm = field { h, _, c -> val x = c - (h - 2) * 0.55; (2.4 * exp(-x * x / 1.5)).let { if (it < 0.05) 0.0 else it } },
            windKmh = field { _, r, c -> 14.0 + c * 1.5 + (3 - r) + 22 * exp(-((r - 5.5) * (r - 5.5)) / 1.5) },
            windFromDeg = field { _, _, _ -> 245.0 },
            modelCount = 7,
        )
    }

    fun state(layer: MapLayer = MapLayer.RAIN, at: Long = now): MapUiState {
        val s = MapUiState(munich, zone, zone, layer, radar(), grid(), now, loading = false)
        return s.copy(index = MapSteps.nearest(s.steps, at))
    }
}
