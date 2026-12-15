package app.betterweather.core.data.cache

import app.betterweather.core.model.Condition
import app.betterweather.core.model.HourlyPoint
import app.betterweather.core.model.SourceForecast
import org.junit.Assert.assertEquals
import org.junit.Test

class CachedForecastCodecTest {
    @Test fun roundTrips() {
        val forecasts = listOf(
            SourceForecast(
                sourceId = "open-meteo:icon_seamless",
                label = "ICON",
                providerId = "open-meteo",
                fetchedAt = 1_765_850_000,
                hourly = listOf(
                    HourlyPoint(1_765_843_200, temperatureC = -1.5, precipitationMm = 0.0, condition = Condition.SNOW),
                    HourlyPoint(1_765_846_800, temperatureC = null, windSpeedMs = 4.2),
                ),
            ),
        )
        assertEquals(forecasts, CachedForecastCodec.decode(CachedForecastCodec.encode(forecasts)))
    }
}
