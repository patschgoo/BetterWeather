package app.betterweather.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class SunTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int = 0) = ZonedDateTime.of(y, mo, d, h, mi, 0, 0, berlin).toEpochSecond()
    private val lat = 48.1372
    private val lon = 11.5761

    @Test fun summerEveningInMunichIsStillDay() {
        assertFalse(Sun.isNight(at(2026, 6, 21, 20, 30), lat, lon))
        assertTrue(Sun.isNight(at(2026, 6, 21, 22, 0), lat, lon))
    }

    @Test fun sunriseAndSunsetToAFewMinutes() {
        val june = Sun.events(at(2026, 6, 21, 0), at(2026, 6, 22, 0), lat, lon)
        assertEquals(listOf(true, false), june.map { it.sunrise })
        assertEquals(at(2026, 6, 21, 5, 14).toDouble(), june[0].time.toDouble(), 180.0)
        assertEquals(at(2026, 6, 21, 21, 18).toDouble(), june[1].time.toDouble(), 180.0)
        val dec = Sun.events(at(2026, 12, 16, 0), at(2026, 12, 17, 0), lat, lon)
        assertEquals(at(2026, 12, 16, 16, 21).toDouble(), dec[1].time.toDouble(), 180.0)
    }

    @Test fun polarNightHasNoEvents() {
        assertTrue(Sun.events(at(2026, 12, 21, 0), at(2026, 12, 22, 0), 78.2, 15.6).isEmpty())
    }

    @Test fun twilightTimesInLowerBavariaInDecember() {
        // Obertattenbach, 17 Dec 2026: first light 05:59, light 07:17, sunrise 07:54, sunset 16:13, dark 16:50, fully dark 18:08.
        val l = Sun.light(at(2026, 12, 17, 0), 48.464, 13.063)
        fun near(h: Int, m: Int, t: Long?) = assertEquals(at(2026, 12, 17, h, m).toDouble(), t!!.toDouble(), 120.0)
        near(5, 59, l.firstLight); near(6, 37, l.nauticalDawn); near(7, 17, l.light); near(7, 54, l.sunrise)
        near(16, 13, l.sunset); near(16, 50, l.dark); near(17, 30, l.nauticalDusk); near(18, 8, l.fullyDark)
        assertEquals(8 * 3600.0 + 19 * 60, l.daylightSeconds.toDouble(), 120.0)
    }

    @Test fun midsummerInTheNorthNeverGetsFullyDark() {
        val l = Sun.light(at(2026, 6, 21, 0), 53.55, 9.99) // Hamburg
        assertTrue(l.sunrise != null && l.sunset != null)
        assertEquals(null, l.fullyDark)
        assertEquals(null, l.firstLight)
    }

    @Test fun polarDayAndNight() {
        assertEquals(86_400L, Sun.light(at(2026, 6, 21, 0), 78.2, 15.6).daylightSeconds)
        assertEquals(0L, Sun.light(at(2026, 12, 21, 0), 78.2, 15.6).daylightSeconds)
    }

    @Test fun darknessGrowsThroughTheTwilights() {
        val noon = Sun.darkness(at(2026, 12, 17, 12), 48.464, 13.063)
        val dusk = Sun.darkness(at(2026, 12, 17, 17, 0), 48.464, 13.063)
        val night = Sun.darkness(at(2026, 12, 17, 22), 48.464, 13.063)
        assertEquals(0f, noon, 0f); assertTrue(dusk in 0.1f..0.6f); assertEquals(1f, night, 0f)
    }
}
