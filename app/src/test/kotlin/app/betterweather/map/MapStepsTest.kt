package app.betterweather.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MapStepsTest {
    @Test fun rainIsRadarThenForecastHours() {
        val s = MapSample.state(MapLayer.RAIN)
        val steps = s.steps
        assertEquals(25, steps.count { it.isRadar })
        assertTrue(steps.take(25).all { it.isRadar })
        val lastRadar = steps[24].time
        assertTrue(steps.drop(25).all { !it.isRadar && it.time > lastRadar })
        assertTrue(steps.last().time <= MapSample.now + 48 * 3600)
        // Opens at the radar picture closest to now.
        assertEquals(12, s.index)
    }

    @Test fun temperatureAndWindStartAtTheCurrentHour() {
        val steps = MapSample.state(MapLayer.TEMPERATURE).steps
        assertTrue(steps.none { it.isRadar })
        assertEquals(MapSample.now - MapSample.now % 3600, steps.first().time)
        assertEquals(49, steps.size)
    }

    @Test fun withoutRadarRainUsesTheForecastOnly() {
        val s = MapSample.state(MapLayer.RAIN).copy(radar = null)
        assertTrue(s.steps.isNotEmpty() && s.steps.none { it.isRadar })
    }

    @Test fun titlesAndSubtitles() {
        val s = MapSample.state(MapLayer.RAIN)
        assertEquals("Now, 22:05", stepTitle(s, MapSample.now))
        assertEquals("22:35", stepTitle(s, MapSample.now + 1800))
        assertEquals("Wed 04:00", stepTitle(s, MapSample.now + 6 * 3600 - 300))
        assertEquals("Rain radar (DWD), measured", stepSubtitle(s, s.steps[0]))
        assertEquals("Rain radar (DWD), next hour", stepSubtitle(s, s.steps[20]))
        assertEquals("Forecast · median of 7 models", stepSubtitle(s, s.steps.last()))
    }

    @Test fun colourScaleBlendsBetweenStops() {
        val scale = ColorScale(listOf(0.0 to 0xFF000000.toInt(), 10.0 to 0xFFFFFFFF.toInt()))
        assertEquals(0xFF000000.toInt(), scale.at(-5.0))
        assertEquals(0xFF808080.toInt(), scale.at(5.0))
        assertEquals(0xFFFFFFFF.toInt(), scale.at(50.0))
    }

    @Test fun windArrowsPointDownwind() {
        val g = MapSample.grid()
        val a = MapArt.arrows(g, 0)
        assertEquals(49, a.size)
        assertEquals(65.0, a[0].arrowDeg!!, 1e-9) // from 245° (WSW) blows towards 65° (ENE)
        assertEquals(9, a.count { it.label != null })
    }
}
