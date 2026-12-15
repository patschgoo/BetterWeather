package app.betterweather.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class LocationTest {
    @Test fun roundsToFourDecimals() {
        val loc = Location("Munich", 48.137154, 11.576124).rounded()
        assertEquals(48.1372, loc.latitude, 0.0)
        assertEquals(11.5761, loc.longitude, 0.0)
    }

    @Test fun cacheKeyIgnoresTinyDifferences() {
        assertEquals(
            Location("a", 48.137154, 11.576124).cacheKey,
            Location("b", 48.137151, 11.576119).cacheKey,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsBadLatitude() { Location("x", 91.0, 0.0) }
}
