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
}
