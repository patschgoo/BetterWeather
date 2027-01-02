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

    @Test fun wetWithoutARainVoteTakesWhatTheWetSourcesSayOrTheTemperature() {
        val cloudy = List(5) { HourlyPoint(0, temperatureC = -2.0, condition = Condition.CLOUDY) }
        assertEquals(Condition.SNOW, WidgetForecastBuilder.conditionAt(cloudy, wet = true))
        val mixed = cloudy.map { it.copy(temperatureC = 2.0) } + List(3) { HourlyPoint(0, temperatureC = 2.0, condition = Condition.SNOW) }
        assertEquals(Condition.SNOW, WidgetForecastBuilder.conditionAt(mixed, wet = true))
    }

    @Test fun aDayWithSnowInTheEveningShowsSnow() {
        val zone = WidgetSample.zone
        val date = LocalDate.of(2026, 12, 16)
        val start = date.atStartOfDay(zone).toEpochSecond()
        // Above zero and cloudy at 13:00; snow from 18:00.
        val f = app.betterweather.core.model.SourceForecast("a", "A", "a", 0, (0 until 24).map { h ->
            val snow = h >= 18
            HourlyPoint(start + h * 3600L, temperatureC = if (snow) -1.0 else 3.0, precipitationMm = if (snow) 0.5 else 0.0,
                condition = if (snow) Condition.SNOW else Condition.CLOUDY)
        })
        val at = app.betterweather.core.consensus.HourPoints.index(listOf(f))
        assertEquals(Condition.SNOW, WidgetForecastBuilder.dayCondition(at, date, zone, wet = true))
        assertEquals(Condition.CLOUDY, WidgetForecastBuilder.dayCondition(at, date, zone, wet = false))
    }

    @Test fun partsHaveTemperaturesInHalfHourZones() {
        val w = WidgetForecastBuilder.build("Delhi", WidgetSample.forecasts(), WidgetSample.start, java.time.ZoneId.of("Asia/Kolkata"))
        assertTrue(w.parts.toString(), w.parts.all { it.tempC != null })
    }

    @Test fun placesNoWidgetShowsAreFetchedNowAndThen() {
        val now = 1_800_000_000L
        assertTrue("shown or never fetched", WidgetRefresh.needsRefresh(null, now))
        assertFalse(WidgetRefresh.needsRefresh(now - 3600, now))
        assertTrue(WidgetRefresh.needsRefresh(now - 6 * 3600, now))
        assertTrue("clock set back", WidgetRefresh.needsRefresh(now + 3600, now))
    }
}
