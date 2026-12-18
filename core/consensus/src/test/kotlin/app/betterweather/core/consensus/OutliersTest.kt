package app.betterweather.core.consensus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class OutliersTest {
    private val date = LocalDate.of(2026, 12, 21)

    private fun day(vararg rows: Pair<String, DoubleArray>): ConsensusDay {
        val s = rows.map { (id, v) -> DailySummary(id, id, date, v[0].takeIf { !it.isNaN() }, v[1].takeIf { !it.isNaN() }, v[2], null,
            v[3].takeIf { !it.isNaN() }?.div(3.6), 24) }
        return ConsensusDay(date, null, null, null, null, null, s)
    }
    private fun r(high: Double, low: Double, rain: Double, windKmh: Double) = doubleArrayOf(high, low, rain, windKmh)
    private val n = Double.NaN

    // Monday 21 December in Obertattenbach, as the person's phone showed it.
    private val monday = day("ecmwf" to r(6.0, 0.0, 0.9, 14.0), "gfs" to r(4.0, 3.0, 11.4, 15.0), "icon" to r(6.0, 3.0, 6.3, 8.0),
        "mf" to r(6.0, 1.0, 0.3, 9.0), "ukmo" to r(4.0, 1.0, 1.2, 13.0), "gem" to r(4.0, -1.0, 0.0, 10.0), "jma" to r(4.0, 0.0, 0.9, 6.0),
        "met" to r(n, n, 1.2, n), "dwd" to r(5.0, 2.0, 4.2, 9.0))
    // Thursday 24 December.
    private val thursday = day("ecmwf" to r(4.0, 0.0, 5.4, 17.0), "gfs" to r(4.0, 2.0, 7.5, 25.0), "icon" to r(4.0, 0.0, 0.5, 8.0),
        "ukmo" to r(2.0, -1.0, 0.0, 5.0), "gem" to r(3.0, -2.0, 0.3, 10.0), "jma" to r(2.0, 0.0, 0.4, 5.0), "met" to r(n, n, 0.5, n),
        "dwd" to r(4.0, 1.0, 0.0, 11.0))

    private fun marks(d: ConsensusDay) = Outliers.of(d).map { "${it.sourceId}:${it.column}:${if (it.above) "+" else "-"}" }.toSet()

    @Test fun mondayMarksTheWetOnesNotTheDryOne() {
        // Most sources have 0 to 1.2 mm: GFS, ICON and DWD are far above, GEM's 0.0 is with the group.
        assertEquals(setOf("gfs:RAIN:+", "icon:RAIN:+", "dwd:RAIN:+"), marks(monday))
    }

    @Test fun thursdayMarksEcmwfAndGfsAndGfsWind() {
        assertEquals(setOf("ecmwf:RAIN:+", "gfs:RAIN:+", "gfs:WIND:+"), marks(thursday))
    }

    @Test fun loneDrySourceAmongWetOnes() {
        val d = day("a" to r(5.0, 0.0, 4.0, 10.0), "b" to r(5.0, 0.0, 5.0, 10.0), "c" to r(5.0, 0.0, 6.0, 10.0),
            "d" to r(5.0, 0.0, 7.0, 10.0), "e" to r(5.0, 0.0, 8.0, 10.0), "f" to r(5.0, 0.0, 0.0, 10.0))
        assertEquals(setOf("f:RAIN:-"), marks(d))
    }

    @Test fun evenSpreadIsNoOutlier() {
        val d = day(*listOf(0.0, 1.0, 3.0, 6.0, 10.0, 15.0).mapIndexed { i, v -> "s$i" to r(5.0, 0.0, v, 10.0) }.toTypedArray())
        assertTrue(marks(d).isEmpty())
    }

    @Test fun halfAndHalfIsASplitNotOutliers() {
        val d = day(*listOf(5.0, 6.0, 7.0, 8.0, 0.0, 0.0, 0.0, 0.1).mapIndexed { i, v -> "s$i" to r(5.0, 0.0, v, 10.0) }.toTypedArray())
        assertTrue(marks(d).isEmpty())
    }

    @Test fun smallDifferencesNeverCount() {
        // 0.0 against 0.4 is far in relative terms but less than 2 mm.
        val d = day(*listOf(0.4, 0.4, 0.4, 0.4, 0.4, 0.0).mapIndexed { i, v -> "s$i" to r(5.0, 0.0, v, 10.0) }.toTypedArray())
        assertTrue(marks(d).isEmpty())
    }

    @Test fun tooFewSources() {
        val d = day("a" to r(5.0, 0.0, 0.0, 10.0), "b" to r(5.0, 0.0, 0.0, 10.0), "c" to r(5.0, 0.0, 9.0, 10.0))
        assertTrue(marks(d).isEmpty())
    }

    @Test fun lowFarBelow() {
        val d = day(*listOf(1.0, 2.0, 1.0, 0.0, 1.0, -6.0).mapIndexed { i, v -> "s$i" to r(6.0, v, 0.0, 10.0) }.toTypedArray())
        assertEquals(setOf("s5:LOW:-"), marks(d))
    }
}
