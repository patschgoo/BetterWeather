package app.betterweather.core.consensus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatsTest {
    @Test fun medianOddAndEven() {
        assertEquals(3.0, Stats.median(listOf(1.0, 3.0, 8.0)), 1e-9)
        assertEquals(2.5, Stats.median(listOf(1.0, 2.0, 3.0, 9.0)), 1e-9)
    }

    @Test fun weightedMedianLeansToHeavierValue() {
        // ECMWF 2°, GFS 3°, a local model 6° counting double: half the weight is at or below 3, so the median sits
        // between 3 and 6.
        val s = Stats.of(listOf(2.0, 3.0, 6.0), weights = listOf(1.0, 1.0, 2.0))!!
        assertEquals(4.5, s.median, 1e-9)
        // The band and count stay one per source.
        assertEquals(2.0, s.bandLow, 1e-9)
        assertEquals(6.0, s.bandHigh, 1e-9)
        assertEquals(3, s.count)
        // Four ordinary sources and one local outlier: as if it were there twice, the median moves only half a step.
        assertEquals(3.5, Stats.of(listOf(1.0, 2.0, 3.0, 4.0, 9.0), weights = listOf(1.0, 1.0, 1.0, 1.0, 2.0))!!.median, 1e-9)
    }

    @Test fun equalWeightsGiveThePlainMedian() {
        val v = listOf(1.0, 2.0, 3.0, 9.0)
        assertEquals(Stats.median(v), Stats.of(v, weights = listOf(2.0, 2.0, 2.0, 2.0))!!.median, 1e-9)
        assertEquals(Stats.median(v), Stats.weightedMedian(v.map { it to 1.0 }), 1e-9)
        assertEquals(3.0, Stats.weightedMedian(listOf(1.0 to 1.0, 3.0 to 1.0, 8.0 to 1.0)), 1e-9)
    }

    @Test fun percentileInterpolates() {
        val v = listOf(0.0, 10.0, 20.0, 30.0, 40.0)
        assertEquals(0.0, Stats.percentile(v, 0.0), 1e-9)
        assertEquals(4.0, Stats.percentile(v, 10.0), 1e-9)
        assertEquals(36.0, Stats.percentile(v, 90.0), 1e-9)
        assertEquals(40.0, Stats.percentile(v, 100.0), 1e-9)
        assertEquals(7.0, Stats.percentile(listOf(7.0), 90.0), 1e-9)
    }

    @Test fun fewSourcesUseMinMaxBand() {
        val s = Stats.of(listOf(4.0, 1.0, 2.5, 3.0))!!
        assertEquals(1.0, s.bandLow, 1e-9)
        assertEquals(4.0, s.bandHigh, 1e-9)
        assertEquals(3.0, s.spread, 1e-9)
        assertEquals(2.625, s.mean, 1e-9)
        assertEquals(2.75, s.median, 1e-9)
        assertEquals(4, s.count)
    }

    @Test fun fiveOrMoreSourcesUsePercentileBand() {
        val s = Stats.of(listOf(0.0, 10.0, 20.0, 30.0, 40.0))!!
        assertEquals(4.0, s.bandLow, 1e-9)
        assertEquals(36.0, s.bandHigh, 1e-9)
        assertEquals(0.0, s.min, 1e-9)
        assertEquals(40.0, s.max, 1e-9)
    }

    @Test fun outlierBarelyMovesMedian() {
        val s = Stats.of(listOf(5.0, 5.2, 4.9, 5.1, 5.0, 12.0))!!
        assertEquals(5.05, s.median, 1e-9)
    }

    @Test fun emptyAndNaN() {
        assertNull(Stats.of(emptyList()))
        assertEquals(1, Stats.of(listOf(Double.NaN, 3.0))!!.count)
    }
}
