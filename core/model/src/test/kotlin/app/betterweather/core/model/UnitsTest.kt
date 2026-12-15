package app.betterweather.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class UnitsTest {
    @Test fun celsiusToFahrenheit() {
        assertEquals(32.0, Units.temperature(0.0, TemperatureUnit.FAHRENHEIT), 1e-9)
        assertEquals(212.0, Units.temperature(100.0, TemperatureUnit.FAHRENHEIT), 1e-9)
        assertEquals(-40.0, Units.temperature(-40.0, TemperatureUnit.FAHRENHEIT), 1e-9)
    }

    @Test fun wind() {
        assertEquals(36.0, Units.wind(10.0, WindUnit.KILOMETRES_PER_HOUR), 1e-9)
        assertEquals(19.438, Units.wind(10.0, WindUnit.KNOTS), 1e-3)
        assertEquals(22.369, Units.wind(10.0, WindUnit.MILES_PER_HOUR), 1e-3)
        assertEquals(5.0, Units.kmhToMs(18.0), 1e-9)
    }

    @Test fun beaufortBoundaries() {
        assertEquals(0, Units.beaufort(0.2))
        assertEquals(1, Units.beaufort(0.5))
        assertEquals(4, Units.beaufort(7.0))
        assertEquals(8, Units.beaufort(20.0))
        assertEquals(12, Units.beaufort(40.0))
    }

    @Test fun precipitationInches() {
        assertEquals(1.0, Units.precipitation(25.4, PrecipitationUnit.INCHES), 1e-9)
    }

    @Test fun compass() {
        assertEquals("N", Units.compass(0.0))
        assertEquals("N", Units.compass(359.0))
        assertEquals("E", Units.compass(90.0))
        assertEquals("SW", Units.compass(225.0))
        assertEquals("N", Units.compass(-5.0))
    }
}
