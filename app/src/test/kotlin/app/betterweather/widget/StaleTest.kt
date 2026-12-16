package app.betterweather.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StaleTest {
    private val f = WidgetSample.widget()

    @Test fun freshForecastHasNoMark() = assertNull(staleHours(f, f.updatedAt + 3600 + 3599))

    @Test fun twoHoursOrMoreIsOld() {
        assertEquals(2, staleHours(f, f.updatedAt + 2 * 3600))
        assertEquals(3, staleHours(f, f.updatedAt + 3 * 3600 + 1200))
    }
}
