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

    @Test fun alarmComesJustAfterTheSetTime() {
        val berlin = java.time.ZoneId.of("Europe/Berlin")
        fun ms(d: Int, h: Int, m: Int) = java.time.ZonedDateTime.of(2026, 12, d, h, m, 0, 0, berlin).toInstant().toEpochMilli()
        assertEquals(ms(16, 7, 1), Notes.nextAlarm(ms(16, 6, 0), 7 * 60, berlin))
        assertEquals(ms(17, 7, 1), Notes.nextAlarm(ms(16, 7, 1), 7 * 60, berlin))
        assertEquals(ms(16, 20, 1), Notes.nextAlarm(ms(16, 7, 30), 20 * 60, berlin))
    }

    @Test fun noteTimesFollowThePhoneNotThePlace() {
        // 07:10 on the phone (Berlin) is 06:10 in Lisbon: the morning note still comes at the phone's 07:00.
        val phone = zone
        val lisbon = java.time.ZoneId.of("Europe/Lisbon")
        val morning = java.time.Instant.ofEpochSecond(at(13, 10)).atZone(phone)
        assertEquals(7, morning.hour)
        val notes = NoteRules.decide("Munich", forecasts, at(13, 10), lisbon, NoteSettings(morning = true), NoteMemory(), phone)
        assertTrue(notes.any { it.kind == NoteKind.MORNING })
    }

    @Test fun theSameRainMovingByAnHourIsToldOnce() {
        val s = NoteSettings(rainSoon = true)
        val (now, note) = (0 until 60 * 4).map { at(0, it * 15) }.firstNotNullOf { now ->
            decide(now, s).firstOrNull { it.kind == NoteKind.RAIN_SOON }?.let { now to it }
        }
        val start = note.key.substringAfter(':').toLong()
        listOf(-2, -1, 1, 2).forEach { h ->
            assertTrue("told for $h h off", decide(now, s, NoteMemory(rainKey = "rain:${start + h * 3600L}")).none { it.kind == NoteKind.RAIN_SOON })
        }
        assertTrue("new rain later", decide(now, s, NoteMemory(rainKey = "rain:${start - 6 * 3600L}")).any { it.kind == NoteKind.RAIN_SOON })
    }

    @Test fun aNoteSetJustBeforeMidnightComesOnce() {
        val berlin = java.time.ZoneId.of("Europe/Berlin")
        fun t(d: Int, h: Int, m: Int) = java.time.ZonedDateTime.of(2026, 12, d, h, m, 0, 0, berlin).toEpochSecond()
        val set = 23 * 60 + 30
        val evening = java.time.LocalDate.of(2026, 12, 16)
        assertEquals(evening, NoteRules.windowDay(t(16, 23, 31), set, berlin))
        assertEquals("still that evening", evening, NoteRules.windowDay(t(17, 0, 15), set, berlin))
        assertEquals(null, NoteRules.windowDay(t(17, 0, 30), set, berlin))
        assertEquals(null, NoteRules.windowDay(t(16, 23, 29), set, berlin))
    }
}
