package app.betterweather.widget

import app.betterweather.core.model.Condition
import app.betterweather.core.model.HourlyPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class WidgetForecastBuilderTest {
    private val f = WidgetSample.widget()
    private fun local(t: Long) = Instant.ofEpochSecond(t).atZone(WidgetSample.zone)

    @Test fun rainStartsAndEndsWithTheMedian() {
        assertNotNull(f.rainStart)
        val start = f.rainStart!!
        assertEquals(LocalDate.of(2026, 12, 17), local(start).toLocalDate())
        assertTrue(local(start).hour in 0..4)
        assertTrue(f.rainEnd!! > start)
        assertEquals(8, f.rainSources) // GEM stays dry
    }

    @Test fun gemDisagreesSoEightOfNineAgree() {
        assertEquals(9, f.sourceCount)
        assertEquals(8, f.agreeNow)
    }

    @Test fun aSourceWithoutRainAmountsIsJudgedOnTemperatureOnly() {
        // Like a DWD station abroad that has temperatures but no rain: it must not count as "dry, so disagrees".
        val all = WidgetSample.forecasts()
        val noRain = all.map { s -> if (s.label == "ECMWF") s.copy(hourly = s.hourly.map { it.copy(precipitationMm = null) }) else s }
        // Wednesday 22:00, as in WidgetSample.widget(): rain is due within 12 hours.
        val w = WidgetForecastBuilder.build("Munich", noRain, WidgetSample.start + 28 * 3600L, WidgetSample.zone)
        assertEquals(9, w.sourceCount)
        assertEquals(8, w.agreeNow) // still only GEM disagrees; ECMWF is not counted as dry
    }

    @Test fun partsStartWithTheCurrentOne() {
        assertEquals(listOf("Evening", "Night", "Morning", "Noon"), f.parts.map { it.name })
        assertEquals(Condition.RAIN, f.parts[2].condition) // Thursday morning
        assertTrue(f.parts[0].night)
    }

    @Test fun daysStartTomorrowAndFlagThursday() {
        assertEquals(LocalDate.of(2026, 12, 17), f.days.first().date)
        assertEquals(5, f.days.size)
        assertFalse(f.days.first().agree)
        assertTrue(f.days[2].agree)
    }

    @Test fun nightSkyAndConditionWithoutCodes() {
        assertTrue(f.nightNow)
        assertEquals(Sky.NIGHT, f.sky)
        assertTrue(f.conditionNow == Condition.PARTLY_CLOUDY || f.conditionNow == Condition.CLOUDY)
        assertEquals(24, f.hours.size)
    }

    @Test fun conditionCodesWinUnlessTheyContradictRain() {
        val sunny = List(3) { HourlyPoint(0, condition = Condition.CLEAR) }
        assertEquals(Condition.CLEAR, WidgetForecastBuilder.conditionAt(sunny, wet = false))
        assertEquals(Condition.RAIN, WidgetForecastBuilder.conditionAt(sunny, wet = true))
        val showers = List(3) { HourlyPoint(0, condition = Condition.SHOWERS) }
        assertEquals(Condition.SHOWERS, WidgetForecastBuilder.conditionAt(showers, wet = true))
    }

    @Test fun noRainMeansNoStart() {
        val dry = WidgetSample.forecasts().map { s -> s.copy(hourly = s.hourly.map { it.copy(precipitationMm = 0.0) }) }
        val w = WidgetForecastBuilder.build("Munich", dry, WidgetSample.start, WidgetSample.zone)
        assertNull(w.rainStart)
        assertEquals("Dry for 12 hours", rainLine(w))
        assertEquals(9, w.agreeNow)
    }

    @Test fun windIsMedianInKmhWithAVectorDirection() {
        val w = WidgetSample.widget()
        // Speeds 4.0..5.6 m/s (+3 when rainy) across nine sources: median 4.8 m/s dry.
        val now = w.hours[0]
        assertTrue("wind ${now.windKmh}", now.windKmh!! in 15.0..30.0)
        assertTrue("gust ${now.gustKmh}", now.gustKmh!! > now.windKmh!!)
        assertTrue("from ${now.windFromDeg}", now.windFromDeg!! in 215.0..240.0)
        assertEquals("SW", compass(225.0))
        assertEquals("N", compass(355.0))
    }
}
