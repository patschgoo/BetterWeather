package app.betterweather.changes

import app.betterweather.core.model.Condition
import app.betterweather.settings.AppSettings
import app.betterweather.settings.SettingsValues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/** Sunday 20 December 2026 in Obertattenbach; "yesterday" and "now" are made-up snapshots of the consensus. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ChangeRulesTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val sunday = LocalDate.of(2026, 12, 20)
    private val midnight = sunday.atStartOfDay(zone).toEpochSecond()
    private fun at(day: Int, hour: Int, minute: Int = 0) = midnight + day * 86_400L + hour * 3600L + minute * 60L
    private val monday = sunday.plusDays(1)
    private val tuesday = sunday.plusDays(2)

    @Before fun english() = AppSettings.setForTest(SettingsValues(language = "en"))

    /** Four days hour by hour; [rain] and [temp] by (day, hour). */
    private fun snap(takenAt: Long, rain: (Int, Int) -> Double = { _, _ -> 0.0 }, temp: (Int, Int) -> Double = { _, h -> 3.0 + (if (h in 10..16) 3 else 0) },
                     gust: Double = 20.0, snow: Boolean = false) = Snapshot(takenAt, 9, (0 until 4 * 24).map { i ->
        val d = i / 24; val h = i % 24
        val r = rain(d, h)
        SnapHour(midnight + i * 3600L, temp(d, h), r, when { r >= 0.1 && snow -> Condition.SNOW; r >= 0.1 -> Condition.RAIN; else -> Condition.CLOUDY },
            if (r >= 0.1) 6 else 1, gust)
    })

    private val dry = snap(at(0, 10) - 86_400)
    private val mondayRain = snap(at(0, 10), rain = { d, h -> if (d == 1 && h in 13..17) 0.8 else 0.0 })

    @Test fun rainComingIsAChangeForTheWorse() {
        val c = ChangeRules.changes(dry, mondayRain, at(0, 10), zone).single()
        assertEquals(ChangeKind.RAIN, c.kind)
        assertEquals(monday, c.date)
        assertEquals(true, c.worse)
        assertTrue(c.parts.toString(), DayPart.AFTERNOON in c.parts)
        assertEquals("Tomorrow: rain now", ChangeNotes.title(c, sunday))
        assertTrue(ChangeNotes.text(c, zone), ChangeNotes.text(c, zone).startsWith("Yesterday: dry. Now from 13:00"))
        assertTrue(ChangeNotes.text(c, zone).endsWith("6 of 9 sources agree"))
    }

    @Test fun rainGoingIsBetter() {
        val c = ChangeRules.changes(mondayRain, dry, at(0, 10), zone).single()
        assertEquals(false, c.worse)
        assertEquals("Tomorrow: dry now", ChangeNotes.title(c, sunday))
    }

    @Test fun aLittleDrizzleEitherWayIsNoChange() {
        val drizzle = snap(at(0, 10), rain = { d, h -> if (d == 1 && h == 15) 0.2 else 0.0 })
        assertTrue(ChangeRules.changes(dry, drizzle, at(0, 10), zone).isEmpty())
    }

    @Test fun rainTurningToSnowIsWorse() {
        val snow = snap(at(0, 10), rain = { d, h -> if (d == 1 && h in 13..17) 0.8 else 0.0 }, snow = true)
        val c = ChangeRules.changes(mondayRain, snow, at(0, 10), zone).single()
        assertEquals(true, c.worse)
        assertEquals("Tomorrow: snow now", ChangeNotes.title(c, sunday))
    }

    @Test fun frostCountsForTheWeatherLevelOnly() {
        val frost = snap(at(0, 10), temp = { d, h -> if (d == 2 && h in 3..7) -1.0 else 3.0 })
        val c = ChangeRules.changes(dry, frost, at(0, 10), zone).single()
        assertEquals(ChangeKind.FROST, c.kind)
        assertEquals(tuesday, c.date)
        assertEquals("Low now -1° instead of 3° · ice possible", ChangeNotes.text(c, zone))
        assertTrue(ChangeRules.changes(dry, frost, at(0, 10), zone, ChangeLevel.RAIN_SNOW).isEmpty())
    }

    @Test fun bigTemperatureJumpsOnlyWithEverything() {
        val warm = snap(at(0, 10), temp = { d, h -> if (d == 1) 12.0 else 3.0 + (if (h in 10..16) 3 else 0) })
        assertTrue(ChangeRules.changes(dry, warm, at(0, 10), zone).isEmpty())
        val c = ChangeRules.changes(dry, warm, at(0, 10), zone, ChangeLevel.EVERYTHING).single()
        assertEquals("Tomorrow: 6° warmer", ChangeNotes.title(c, sunday))
    }

    @Test fun onlyTheDaysWatched() {
        val wed = snap(at(0, 10), rain = { d, h -> if (d == 3 && h in 13..17) 0.8 else 0.0 })
        assertTrue(ChangeRules.changes(dry, wed, at(0, 10), zone, days = 3).isEmpty())
        assertEquals(1, ChangeRules.changes(dry, wed, at(0, 10), zone, days = 7).size)
    }

    @Test fun baselineIsTheSnapshotFromADayAgo() {
        val now = at(1, 10)
        val snaps = (0..30).map { Snapshot(now - it * 3600L, 9, emptyList()) }
        assertEquals(now - 24 * 3600L, ChangeRules.baseline(snaps, now)!!.takenAt)
        assertNull("nothing old enough yet", ChangeRules.baseline(snaps.take(10), now))
    }

    /* ---------- which notes, when ---------- */

    private val on = ChangeSettings(on = true)

    @Test fun soonChangesComeRightAwayAndOnce() {
        // Sunday 10:00: rain this afternoon (within 12 hours).
        val today = snap(at(0, 10), rain = { d, h -> if (d == 0 && h in 14..17) 1.0 else 0.0 })
        val (notes, memory) = ChangeNotes.decide(dry, today, at(0, 10), zone, on, ChangeMemory())
        val n = notes.single()
        assertEquals(ChangeNoteType.CHANGE, n.type)
        assertEquals("Today: rain now", n.title)
        assertEquals(sunday, n.date)
        assertTrue("before and after icons", n.parts.isNotEmpty())
        assertTrue("not again", ChangeNotes.decide(dry, today, at(0, 10, 15), zone, on, memory).first.isEmpty())
    }

    @Test fun laterDaysWaitForTheEvening() {
        val (morning, memory) = ChangeNotes.decide(dry, mondayRain, at(0, 0, 0) + 9 * 3600, zone, on.copy(), ChangeMemory())
        // Monday afternoon is more than 12 hours after Sunday 09:00.
        assertTrue(morning.isEmpty())
        val (evening, after) = ChangeNotes.decide(dry, mondayRain, at(0, 18, 10), zone, on, memory)
        assertEquals("Tomorrow: rain now", evening.single().title)
        assertEquals(sunday.toString(), after.eveningDate)
        assertTrue("once a day", ChangeNotes.decide(dry, mondayRain, at(0, 18, 40), zone, on, after).first.isEmpty())
    }

    @Test fun severalLaterChangesMakeOneEveningNote() {
        val both = snap(at(0, 18), rain = { d, h -> if (d == 1 && h in 13..17) 0.8 else 0.0 }, temp = { d, h -> if (d == 2 && h in 3..7) -1.0 else 3.0 })
        val n = ChangeNotes.decide(dry, both, at(0, 18, 10), zone, on, ChangeMemory()).first.single()
        assertEquals(ChangeNoteType.EVENING, n.type)
        assertEquals(listOf("Tomorrow: rain now", "Tuesday: frost now"), n.lines)
    }

    @Test fun quietAtNight() {
        val night = snap(at(0, 23), rain = { d, h -> if (d == 1 && h in 6..9) 1.0 else 0.0 })
        assertTrue(ChangeNotes.decide(dry, night, at(0, 23), zone, on, ChangeMemory(), zone).first.isEmpty())
        // At 07:00 the morning rain is told.
        assertEquals(1, ChangeNotes.decide(dry, night, at(1, 7, 5), zone, on, ChangeMemory(), zone).first.size)
    }

    @Test fun goodNewsCanBeSwitchedOff() {
        val today = snap(at(0, 10), rain = { d, h -> if (d == 0 && h in 14..17) 1.0 else 0.0 })
        assertEquals(1, ChangeNotes.decide(today, dry, at(0, 10), zone, on, ChangeMemory()).first.size)
        assertTrue(ChangeNotes.decide(today, dry, at(0, 10), zone, on.copy(better = false), ChangeMemory()).first.isEmpty())
    }

    @Test fun aDayThatFlipsBackGetsOneShakyNote() {
        val wet = snap(at(0, 10), rain = { d, h -> if (d == 0 && h in 14..17) 1.0 else 0.0 })
        // Rain was told at 04:00; at 10:00 it is gone again.
        val told = ChangeMemory(lastWorse = mapOf("$sunday|RAIN" to (true to at(0, 4))))
        val (notes, memory) = ChangeNotes.decide(wet, dry, at(0, 10), zone, on, told)
        val n = notes.single()
        assertEquals(ChangeNoteType.SHAKY, n.type)
        assertEquals("Today: the forecast is shaky", n.title)
        assertNotNull(memory.shaky["$sunday|RAIN"])
        // Flipping again soon after: quiet.
        assertTrue(ChangeNotes.decide(dry, wet, at(0, 11), zone, on, memory).first.isEmpty())
    }

    @Test fun plansAreWatchedCloselyAndNotedTheEveningBefore() {
        val plan = Plan("p1", "Walk", monday, 13 * 60, 15 * 60)
        val s = on.copy(plans = listOf(plan))
        // A little rain (0.4 mm) during the walk is enough for a plan, though not for a day part.
        val light = snap(at(0, 10), rain = { d, h -> if (d == 1 && h == 14) 0.4 else 0.0 })
        val (notes, memory) = ChangeNotes.decide(dry, light, at(0, 10), zone, s, ChangeMemory())
        val n = notes.single { it.type == ChangeNoteType.PLAN }
        assertEquals("Walk: rain now", n.title)
        assertTrue(ChangeNotes.decide(dry, light, at(0, 11), zone, s, memory).first.none { it.type == ChangeNoteType.PLAN })
        val eve = ChangeNotes.decide(dry, light, at(0, 18, 5), zone, s, memory).first.single { it.type == ChangeNoteType.PLAN_EVE }
        assertEquals("Tomorrow: Walk", eve.title)
    }

    @Test fun offMeansNothing() {
        assertTrue(ChangeNotes.decide(dry, mondayRain, at(0, 18, 10), zone, ChangeSettings(), ChangeMemory()).first.isEmpty())
    }

    /* ---------- storage ---------- */

    @Test fun snapshotsMemoryAndPlansSurviveSaving() {
        val back = ChangeStore.decode(ChangeStore.encode(listOf(mondayRain)))
        assertEquals(mondayRain.hours.size, back.single().hours.size)
        assertEquals(mondayRain.hours[37].rainMm, back.single().hours[37].rainMm, 0.01)
        assertEquals(Condition.RAIN, back.single().hours[37].condition)
        val m = ChangeMemory(mapOf("a" to 1L), mapOf("t" to (true to 2L)), mapOf("t" to Shaky(1, "DRDD", 3)), "2026-12-20")
        assertEquals(m, ChangeStore.decodeMemory(ChangeStore.encodeMemory(m)))
        val plans = listOf(Plan("x", "Walk", monday, 600, 720))
        assertEquals(plans, ChangeStore.decodePlans(ChangeStore.encodePlans(plans)))
        assertFalse(ChangeStore.decodePlans("not json").isNotEmpty())
    }

    @Test fun aToldRainIsNotToldAgainWhenItsMorningIsOver() {
        val wet = snap(at(0, 10), rain = { d, h -> if (d == 0 && h in 8..17) 1.0 else 0.0 })
        val (first, memory) = ChangeNotes.decide(dry, wet, at(0, 7, 30), zone, on, ChangeMemory())
        assertEquals("Today: rain now", first.single().title)
        // The morning part has passed: fewer parts, same rain.
        assertTrue(ChangeNotes.decide(dry, wet, at(0, 12), zone, on, memory).first.isEmpty())
        // Rain turning to snow is news.
        val snow = snap(at(0, 10), rain = { d, h -> if (d == 0 && h in 8..17) 1.0 else 0.0 }, snow = true)
        assertEquals(1, ChangeNotes.decide(dry, snow, at(0, 12), zone, on, memory).first.size)
    }

    @Test fun snapshotsFromBeforeTheHourFixAreMovedToTheHoursStart() {
        val old = ChangeStore.encode(listOf(mondayRain)).replace("\"v\":2,", "").replace(",\"v\":2", "")
        assertFalse(old.contains("\"v\""))
        val back = ChangeStore.decode(old).single()
        // Kept at 13:00 to 17:00 as "the hour before": really 12:00 to 17:00.
        assertEquals(0.8, back.at(at(1, 12))!!.rainMm, 0.01)
        assertEquals(0.0, back.at(at(1, 17))!!.rainMm, 0.01)
        assertEquals(mondayRain.at(at(1, 17))!!.tempC, back.at(at(1, 17))!!.tempC)
    }

    @Test fun snapshotsHaveHoursInIndia() {
        val s = ChangeRules.snapshot(app.betterweather.widget.WidgetSample.forecasts(), app.betterweather.widget.WidgetSample.start, ZoneId.of("Asia/Kolkata"))
        assertTrue(s.hours.size > 100)
    }
}
