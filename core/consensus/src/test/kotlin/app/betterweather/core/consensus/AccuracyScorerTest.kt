package app.betterweather.core.consensus

import app.betterweather.core.model.AccuracyRules
import app.betterweather.core.model.HourlyPoint
import app.betterweather.core.model.Observation
import app.betterweather.core.model.PlaceAccuracy
import app.betterweather.core.model.SourceForecast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class AccuracyScorerTest {
    private val hours = (0 until 7 * 24).map { it * 3600L }
    private fun truth(t: Long) = 5 + 4 * sin(t / 3600.0 / 24 * 2 * Math.PI)
    private val obs = hours.map { Observation(it, truth(it), 3.0, wet = (it / 3600) % 10 == 0L) }

    /** A source that misses the temperature by [off] and gets rain right unless [rainWrong]. */
    private fun source(off: Double, rainWrong: Boolean = false, from: Int = 0) =
        hours.drop(from).associateWith { t ->
            val wet = (t / 3600) % 10 == 0L
            HourlyPoint(t, temperatureC = truth(t) + off * (if ((t / 3600) % 2 == 0L) 1 else -1), windSpeedMs = 3.0 + off / 2,
                precipitationMm = if (wet != rainWrong) 1.0 else 0.0)
        }

    @Test fun accurateSourcesCountFullyWorseOnesLess() {
        val past = mapOf("good" to source(0.5), "alsoGood" to source(0.55), "ok" to source(1.0), "bad" to source(3.0, rainWrong = true))
        val s = AccuracyScorer.score(obs, past).associateBy { it.sourceId }
        assertEquals(1.0, s.getValue("good").weight, 1e-9)
        assertEquals(1.0, s.getValue("alsoGood").weight, 1e-9)
        assertTrue(s.getValue("ok").weight < 1.0 && s.getValue("ok").weight > AccuracyRules.MIN_WEIGHT)
        assertEquals(AccuracyRules.MIN_WEIGHT, s.getValue("bad").weight, 1e-9)
        assertEquals(0.5, s.getValue("good").tempErrorC!!, 1e-6)
        assertEquals(1.0, s.getValue("good").rainRight!!, 1e-9)
        assertEquals(0.0, s.getValue("bad").rainRight!!, 1e-9)
    }

    @Test fun sourceWithFewHoursIsStillMeasuringAndCountsFully() {
        val past = mapOf("a" to source(0.5), "b" to source(1.5), "new" to source(3.0, from = hours.size - 48))
        val s = AccuracyScorer.score(obs, past).associateBy { it.sourceId }
        assertTrue(s.getValue("new").measuring)
        assertEquals(48, s.getValue("new").hours)
        assertEquals(1.0, s.getValue("new").weight, 1e-9)
        assertTrue(!s.getValue("a").measuring && !s.getValue("b").measuring)
    }

    @Test fun weightsNeedTwoJudgedSources() {
        val one = PlaceAccuracy("k", 0, scores = AccuracyScorer.score(obs, mapOf("a" to source(0.5), "new" to source(1.0, from = 150))))
        assertTrue(one.weights().isEmpty())
        val two = PlaceAccuracy("k", 0, scores = AccuracyScorer.score(obs, mapOf("a" to source(0.5), "b" to source(2.0))))
        assertEquals(setOf("a", "b"), two.weights().keys)
    }

    @Test fun measuredWeightReplacesTheFixedLocalRule() {
        val local = SourceForecast("x", "x", "p", 0, emptyList(), localUntil = Long.MAX_VALUE)
        assertEquals(SourceForecast.LOCAL_WEIGHT, local.weightAt(10), 1e-9)
        assertEquals(0.5, local.copy(skillWeight = 0.5).weightAt(10), 1e-9)
    }

    @Test fun weightRule() {
        assertEquals(1.0, AccuracyRules.weightFor(1.0), 1e-9)
        assertEquals(1.0, AccuracyRules.weightFor(0.9), 1e-9)
        assertEquals(0.5, AccuracyRules.weightFor(0.65), 1e-9)
        assertEquals(AccuracyRules.MIN_WEIGHT, AccuracyRules.weightFor(0.3), 1e-9)
    }

    @Test fun nearbyPlacesShareOneKey() {
        val a = app.betterweather.core.model.Location("a", 48.137, 11.576)
        val b = app.betterweather.core.model.Location("b", 48.14, 11.59)
        assertEquals(AccuracyRules.placeKey(a), AccuracyRules.placeKey(b))
        assertEquals("48.1,11.6", AccuracyRules.placeKey(a))
    }
}
