package app.betterweather.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConditionTest {
    @Test fun mapsWmoCodes() {
        assertEquals(Condition.CLEAR, Condition.fromWmo(0))
        assertEquals(Condition.PARTLY_CLOUDY, Condition.fromWmo(2))
        assertEquals(Condition.FOG, Condition.fromWmo(45))
        assertEquals(Condition.HEAVY_RAIN, Condition.fromWmo(65))
        assertEquals(Condition.SNOW, Condition.fromWmo(75))
        assertEquals(Condition.THUNDERSTORM, Condition.fromWmo(99))
        assertNull(Condition.fromWmo(null))
        assertNull(Condition.fromWmo(42))
    }
}
