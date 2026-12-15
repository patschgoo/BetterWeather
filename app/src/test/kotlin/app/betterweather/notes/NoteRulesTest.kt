package app.betterweather.notes

import app.betterweather.settings.NoteSettings
import app.betterweather.widget.WidgetSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The sample starts Tuesday 18:00 in Munich; rain comes Thursday morning, and GEM misses it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NoteRulesTest {
    private val forecasts = WidgetSample.forecasts()
    private val zone = WidgetSample.zone
    private val tue18 = WidgetSample.start
    private fun at(hours: Int, minutes: Int = 0) = tue18 + hours * 3600L + minutes * 60L
    private fun decide(now: Long, s: NoteSettings, memory: NoteMemory = NoteMemory()) =
        NoteRules.decide("Munich", forecasts, now, zone, s, memory)

    @Test fun nothingWhenAllOff() = assertTrue(decide(at(2), NoteSettings()).isEmpty())

    @Test fun statusBarShowsTemperatureAndPlace() {
        val n = decide(at(4), NoteSettings(statusBar = true)).single()
        assertEquals(NoteKind.STATUS, n.kind)
        assertTrue(n.title, n.title.endsWith("° Munich"))
        assertNotNull(n.tempC)
    }

    @Test fun rainHeadsUpComesOnceBeforeTheRain() {
        val s = NoteSettings(rainSoon = true)
        val first = (0 until 60 * 4).map { at(0, it * 15) }.firstNotNullOfOrNull { now ->
            decide(now, s).firstOrNull { it.kind == NoteKind.RAIN_SOON }?.let { now to it }
        }
        assertNotNull("a heads-up before Thursday's rain", first)
        val (now, note) = first!!
        assertTrue(note.title, note.title.startsWith("Rain from"))
        assertTrue("not again for the same rain", decide(now + 15 * 60, s, NoteMemory(rainKey = note.key)).none { it.kind == NoteKind.RAIN_SOON })
    }

    @Test fun eveningNoteOnlyWhenTomorrowsRainIsDisputed() {
        val s = NoteSettings(eveningDisagree = true)
        // Tuesday 20:10: Wednesday is undisputed, so only a silent marker.
        assertEquals("", decide(at(2, 10), s).single().title)
        // Wednesday 20:10: Thursday's rain is disputed.
        val wed = decide(at(26, 10), s).single()
        assertEquals("Sources disagree about tomorrow's rain", wed.title)
        assertTrue(wed.text, wed.text.contains("GEM"))
        // Outside the hour after 20:00, or already done today: nothing.
        assertTrue(decide(at(27, 30), s).isEmpty())
        assertTrue(decide(at(26, 20), s, NoteMemory(eveningDate = wed.key.substringAfter(':'))).isEmpty())
    }

    @Test fun morningNoteOnThursday() {
        val n = decide(at(37, 10), NoteSettings(morning = true)).single()
        assertEquals(NoteKind.MORNING, n.kind)
        assertTrue(n.title, n.title.isNotEmpty())
    }
}
