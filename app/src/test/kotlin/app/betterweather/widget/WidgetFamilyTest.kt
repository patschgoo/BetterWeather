package app.betterweather.widget

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetFamilyTest {
    private fun weather(w: Int, h: Int, looks: Set<String> = emptySet()) = WidgetFamily.WEATHER.pick(w.dp, h.dp, looks).id

    @Test fun weatherPicksTheDesignMadeForEachSize() {
        assertEquals("circle", weather(76, 76))
        assertEquals("pill", weather(170, 76))
        assertEquals("square", weather(170, 180))
        assertEquals("rain_strip", weather(350, 76))
        assertEquals("day_parts", weather(350, 180))
        assertEquals("overview", weather(350, 280))
    }

    @Test fun betweenTwoSizesTheSmallerDesignStays() {
        assertEquals("square", weather(260, 180))
        assertEquals("pill", weather(260, 76))
        assertEquals("square", weather(170, 280))
    }

    @Test fun aChosenLookWinsOnlyAtItsSize() {
        assertEquals("ring", weather(76, 76, setOf("ring")))
        assertEquals("square", weather(170, 180, setOf("ring")))
        assertEquals("clock_rain", WidgetFamily.CLOCK.pick(350.dp, 180.dp, setOf("clock_rain")).id)
        assertEquals("big_clock_glass", WidgetFamily.CLOCK.pick(350.dp, 180.dp).id)
    }

    @Test fun looksAreTheSizesWithSeveralDesigns() {
        assertEquals(listOf("1 × 1"), WidgetFamily.WEATHER.looks.keys.toList())
        assertEquals(listOf("4 × 2"), WidgetFamily.CLOCK.looks.keys.toList())
        assertEquals(listOf("4 × 2"), WidgetFamily.RADAR.looks.keys.toList())
        assertEquals(emptyList<String>(), WidgetFamily.WIND.looks.keys.toList())
    }

    @Test fun tooSmallFallsBackToTheFirstDesign() {
        assertEquals("clock_line", WidgetFamily.CLOCK.pick(100.dp, 40.dp).id)
    }
}
