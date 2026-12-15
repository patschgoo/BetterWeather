package app.betterweather.compare

import app.betterweather.core.model.HourlyPoint
import app.betterweather.core.model.SourceForecast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class CompareBuilderTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val start = ZonedDateTime.of(2026, 12, 15, 18, 0, 0, 0, zone).toEpochSecond()

    private fun src(id: String, label: String, hours: Int, temp: (Int) -> Double?) = SourceForecast(
        id, label, "p", 0, (0 until hours).map { HourlyPoint(start + it * 3600L, temperatureC = temp(it), precipitationMm = 0.5) },
    )

    @Test fun hourlyStartsAtTheCurrentHourAndAligns() {
        val a = src("met-norway", "MET Norway", 72) { it.toDouble() }
        val b = src("open-meteo:icon_seamless", "ICON", 30) { 1.0 }
        val d = CompareBuilder.hourly(listOf(a, b), now = start + 1800)
        assertEquals(48, d.temperature.times.size)
        assertEquals(start, d.temperature.times.first())
        // Known order: Open-Meteo models before MET Norway.
        assertEquals(listOf("open-meteo:icon_seamless", "met-norway"), d.sources.map { it.sourceId })
        val icon = d.temperature.series[0].values
        assertEquals(1.0, icon[29]!!, 0.0)
        assertNull(icon[30]) // ICON ends after 30 hours
        assertEquals(47.0, d.temperature.series[1].values[47]!!, 0.0)
    }

    @Test fun dailyUsesLocalDaysAndSkipsShortOnes() {
        val a = src("met-norway", "MET Norway", 60) { it.toDouble() } // Tue 18:00 .. Fri 05:00
        val d = CompareBuilder.daily(listOf(a), zone, LocalDate.of(2026, 12, 15), days = 4)
        val highs = d.temperature.series.single().values
        val lows = d.temperatureLow!!.series.single().values
        // Tue has 6 hours (18–23): counted. Wed: hours 6..29. Thu: 30..53. Fri: 54..59 (6 hours).
        assertEquals(5.0, highs[0]!!, 0.0)
        assertEquals(29.0, highs[1]!!, 0.0)
        assertEquals(30.0, lows[2]!!, 0.0)
        assertEquals(59.0, highs[3]!!, 0.0)
        assertEquals(12.0, d.rain.series.single().values[1]!!, 1e-9) // 24 h × 0.5 mm
    }

    @Test fun dayRunsFromLocalMidnightToMidnight() {
        val a = src("met-norway", "MET Norway", 72) { it.toDouble() } // Tue 18:00 onwards
        val d = CompareBuilder.day(listOf(a), zone, LocalDate.of(2026, 12, 16))
        assertEquals(24, d.temperature.times.size)
        assertEquals(ZonedDateTime.of(2026, 12, 16, 0, 0, 0, 0, zone).toEpochSecond(), d.temperature.times.first())
        assertEquals(6.0, d.temperature.series.single().values.first()!!, 0.0) // Wed 00:00 is hour 6
        // Clock change: the last Sunday of March has 23 hours in Berlin.
        assertEquals(23, CompareBuilder.day(listOf(a), zone, LocalDate.of(2027, 3, 28)).temperature.times.size)
    }

    @Test fun emptyChartIsDetected() {
        val a = src("met-norway", "MET Norway", 48) { 1.0 }
        val d = CompareBuilder.hourly(listOf(a), now = start)
        assertTrue(d.rainChance.isEmpty)
    }

    @Test fun consensusPerPositionIgnoresMissingSources() {
        val a = src("met-norway", "MET Norway", 48) { 2.0 }
        val b = src("open-meteo:icon_seamless", "ICON", 10) { 4.0 }
        val d = CompareBuilder.hourly(listOf(a, b), now = start)
        val first = d.temperature.consensus[0]!!
        assertEquals(3.0, first.median, 1e-9)
        assertEquals(2.0, first.bandLow, 1e-9)
        assertEquals(4.0, first.bandHigh, 1e-9)
        assertEquals(1, d.temperature.consensus[20]!!.count)
        assertEquals(2, d.temperature.sourceCount)
    }
}
