package app.betterweather.core.data.maps

import app.betterweather.core.data.net.HttpClientFactory
import app.betterweather.core.data.providers.OpenMeteoProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A grid response written in Open-Meteo's multi-location, multi-model shape. */
class ForecastGridClientTest {
    private val models = listOf(OpenMeteoProvider.Model("a", "A"), OpenMeteoProvider.Model("b", "B"), OpenMeteoProvider.Model("c", "C"))
    private val client = ForecastGridClient(HttpClientFactory.create(), models = models)

    private fun body(rows: Int, cols: Int, hours: Int): String {
        val locs = (0 until rows * cols).map { p ->
            val vars = models.mapIndexed { m, model ->
                // Temperatures 1, 2, 3 + point index; wind from 350°, 10° and 0°.
                val t = (0 until hours).joinToString(",") { "${m + 1 + p}" }
                val r = (0 until hours).joinToString(",") { h -> if (h == 1) "${m * 0.5}" else "0" }
                val w = (0 until hours).joinToString(",") { "${10 + m * 10}" }
                val d = (0 until hours).joinToString(",") { listOf("350", "10", "0")[m] }
                val tNull = if (model.apiName == "c" && p == 0) (0 until hours).joinToString(",") { "null" } else t
                """"temperature_2m_${model.apiName}":[$tNull],"precipitation_${model.apiName}":[$r],"wind_speed_10m_${model.apiName}":[$w],"wind_direction_10m_${model.apiName}":[$d]"""
            }.joinToString(",")
            """{"latitude":48,"longitude":11,"hourly":{"time":[${(0 until hours).joinToString(",") { "${1_797_354_000 + it * 3600}" }}],$vars}}"""
        }
        return "[" + locs.joinToString(",") + "]"
    }

    @Test fun mediansPerPointAndHour() {
        val (lats, lons) = client.gridFor(48.14, 11.58, rows = 3, cols = 3)
        val g = client.parse(body(3, 3, 4), lats, lons)!!
        assertEquals(4, g.times.size)
        assertEquals(3, g.modelCount)
        assertEquals(2.0 + 4, g.temperatureC[0][4], 1e-9) // point 4: 5, 6, 7
        assertEquals(1.5, g.temperatureC[0][0], 1e-9) // point 0, model c missing: 1, 2
        // The response's second hour is the rain that fell before it, so it belongs to the first step.
        assertEquals(0.5, g.rainMm[0][3], 1e-9)
        assertEquals(0.0, g.rainMm[1][3], 1e-9)
        assertEquals(20.0, g.windKmh[2][8], 1e-9)
    }

    @Test fun windDirectionIsAVectorAverage() {
        val (lats, lons) = client.gridFor(48.14, 11.58, rows = 3, cols = 3)
        val d = client.parse(body(3, 3, 2), lats, lons)!!.windFromDeg[0][5]
        assertTrue("north-ish, got $d", d < 5 || d > 355)
    }

    @Test fun gridRunsNorthToSouthAndWestToEast() {
        val (lats, lons) = client.gridFor(48.0, 11.0)
        assertEquals(49.5, lats.first(), 1e-9)
        assertEquals(46.5, lats.last(), 1e-9)
        assertEquals(8.8, lons.first(), 1e-9)
        assertEquals(13.2, lons.last(), 1e-9)
        val (la, lo) = client.gridFor(48.14, 11.58, rows = 3, cols = 3)
        val g = client.parse(body(3, 3, 2), la, lo)!!
        // Sampling at a grid point returns that point's value.
        assertEquals(g.temperatureC[0][4], g.sample(g.temperatureC[0], la[1], lo[1]), 1e-9)
    }
}
