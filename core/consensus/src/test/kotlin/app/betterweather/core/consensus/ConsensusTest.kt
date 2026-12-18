package app.betterweather.core.consensus

import app.betterweather.core.model.HourlyPoint
import app.betterweather.core.model.SourceForecast
import app.betterweather.core.model.Variable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class ConsensusTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val consensus = Consensus()
    /** Wednesday 2026-12-16 00:00 Berlin. */
    private val wed = ZonedDateTime.of(2026, 12, 16, 0, 0, 0, 0, zone).toEpochSecond()
    private val today = LocalDate.of(2026, 12, 15)

    private fun source(id: String, hours: Int = 48, f: (Int) -> HourlyPoint) =
        SourceForecast(id, id, "test", 0, (0 until hours).map(f))

    private fun pt(h: Int, temp: Double? = null, pop: Double? = null, rain: Double? = null, wind: Double? = null) =
        HourlyPoint(time = wed + h * 3600L, temperatureC = temp, precipitationProbabilityPct = pop, precipitationMm = rain, windSpeedMs = wind)

    @Test fun hourlyAlignsSourcesByTime() {
        val a = source("a") { pt(it, temp = 1.0) }
        val b = source("b") { pt(it, temp = 3.0) }
        val c = source("c", hours = 24) { pt(it, temp = 8.0) } // shorter horizon
        val hours = consensus.hourly(listOf(a, b, c))
        assertEquals(48, hours.size)
        assertEquals(3.0, hours[0][Variable.TEMPERATURE]!!.median, 1e-9)
        assertEquals(3, hours[0][Variable.TEMPERATURE]!!.count)
        assertEquals(2.0, hours[30][Variable.TEMPERATURE]!!.median, 1e-9)
        assertEquals(2, hours[30][Variable.TEMPERATURE]!!.count)
    }

    @Test fun localModelCountsDoubleUntilItsHorizon() {
        val a = source("a") { pt(it, temp = 1.0) }
        val b = source("b") { pt(it, temp = 2.0) }
        // A local model, detailed for the first 24 hours only.
        val local = source("local") { pt(it, temp = 8.0) }.copy(localUntil = wed + 24 * 3600L)
        val hours = consensus.hourly(listOf(a, b, local))
        assertEquals(5.0, hours[0][Variable.TEMPERATURE]!!.median, 1e-9)
        assertEquals(3, hours[0][Variable.TEMPERATURE]!!.count)
        assertEquals(2.0, hours[30][Variable.TEMPERATURE]!!.median, 1e-9)

        val day = consensus.daily(listOf(a, b, local), zone).first()
        assertEquals(5.0, day.high!!.median, 1e-9)
        assertEquals(2.0, consensus.daily(listOf(a, b, local), zone)[1].high!!.median, 1e-9)
    }

    @Test fun hourlyRespectsWindow() {
        val a = source("a") { pt(it, temp = 1.0) }
        val hours = consensus.hourly(listOf(a), from = wed + 3600 * 10, until = wed + 3600 * 20)
        assertEquals(10, hours.size)
        assertEquals(wed + 3600 * 10, hours.first().time)
    }

    @Test fun missingVariablesAreLeftOut() {
        val a = source("a") { pt(it, temp = 1.0) }
        val hours = consensus.hourly(listOf(a))
        assertEquals(null, hours[0][Variable.PRECIPITATION_PROBABILITY])
    }

    @Test fun agreementScore() {
        assertEquals(100, consensus.agreement(Stats.of(listOf(5.0, 5.0, 5.0))!!, Variable.TEMPERATURE))
        assertEquals(50, consensus.agreement(Stats.of(listOf(2.0, 6.0))!!, Variable.TEMPERATURE))
        assertEquals(0, consensus.agreement(Stats.of(listOf(0.0, 20.0))!!, Variable.TEMPERATURE))
        assertEquals(100, consensus.agreement(Stats.of(listOf(3.0))!!, Variable.TEMPERATURE))
    }

    @Test fun dailySummariesUseLocalDays() {
        // 48 hours from Wednesday 00:00 Berlin = Wednesday and Thursday.
        val a = source("a") { pt(it, temp = it.toDouble() / 2, rain = if (it in 30..33) 1.5 else 0.0, wind = 3.0) }
        val days = consensus.dailySummaries(listOf(a), zone)
        assertEquals(listOf(LocalDate.of(2026, 12, 16), LocalDate.of(2026, 12, 17)), days.map { it.date })
        assertEquals(0.0, days[0].lowC!!, 1e-9)
        assertEquals(11.5, days[0].highC!!, 1e-9)
        assertEquals(0.0, days[0].rainMm!!, 1e-9)
        assertEquals(6.0, days[1].rainMm!!, 1e-9)
        assertEquals(24, days[1].hours)
    }

    @Test fun shortDaysAreDropped() {
        val a = source("a", hours = 26) { pt(it, temp = 1.0) } // Thursday has only 2 hours
        assertEquals(1, consensus.dailySummaries(listOf(a), zone).size)
    }

    @Test fun flagsRainDisagreementByChance() {
        val wet = source("wet") { pt(it, temp = 5.0, pop = if (it in 30..36) 80.0 else 10.0) }
        val dry = source("dry") { pt(it, temp = 5.0, pop = 10.0) }
        val flags = consensus.disagreements(consensus.daily(listOf(wet, dry), zone), today)
        assertEquals(listOf("Models disagree on rain Thursday"), flags.map { it.message })
        assertEquals(DisagreementKind.RAIN, flags.single().kind)
    }

    @Test fun flagsRainDisagreementByAmount() {
        val wet = source("wet") { pt(it, temp = 5.0, rain = if (it in 6..9) 1.0 else 0.0) }
        val dry = source("dry") { pt(it, temp = 5.0, rain = 0.0) }
        val flags = consensus.disagreements(consensus.daily(listOf(wet, dry), zone), today)
        assertEquals(listOf("Models disagree on rain tomorrow"), flags.map { it.message })
    }

    @Test fun noFlagWhenSourcesRoughlyAgree() {
        val a = source("a") { pt(it, temp = 5.0, pop = 70.0, rain = 0.5, wind = 4.0) }
        val b = source("b") { pt(it, temp = 6.5, pop = 50.0, rain = 0.4, wind = 6.0) }
        assertTrue(consensus.disagreements(consensus.daily(listOf(a, b), zone), today).isEmpty())
    }

    @Test fun flagsTemperatureAndWind() {
        val warm = source("warm") { pt(it, temp = 12.0, wind = 2.0) }
        val cold = source("cold") { pt(it, temp = 5.0, wind = 10.0) }
        val msgs = consensus.disagreements(consensus.daily(listOf(warm, cold), zone), today).map { it.message }
        assertTrue(msgs.toString(), "Models disagree on the high tomorrow (5° to 12°)" in msgs)
        assertTrue(msgs.toString(), "Models disagree on wind Thursday" in msgs)
    }

    @Test fun dailyConsensusCombinesSources() {
        val sources = (1..5).map { i -> source("s$i") { pt(it, temp = i.toDouble() + (it % 24) / 23.0) } }
        val day = consensus.daily(sources, zone).first()
        assertEquals(5, day.sources.size)
        assertEquals(4.0, day.high!!.median, 1e-9)
        assertEquals(3.0, day.low!!.median, 1e-9)
        // 5 sources: band is the 10th–90th percentile.
        assertEquals(2.4, day.high!!.bandLow, 1e-9)
        assertEquals(5.6, day.high!!.bandHigh, 1e-9)
    }

    @Test fun partOfADayIsNotADisagreement() {
        // A model with the whole of Wednesday, rain in the morning and 9° at noon.
        val whole = source("whole") { pt(it, temp = if (it in 11..15) 9.0 else 3.0, rain = if (it in 6..9) 1.0 else 0.0, wind = 3.0) }
        // A source that starts at 18:00 (like MET Norway in the evening): dry and cool for the rest of the day.
        val evening = SourceForecast("evening", "evening", "test", 0, (18 until 48).map { pt(it, temp = 3.0, rain = 0.0, wind = 3.0) })
        val days = consensus.daily(listOf(whole, evening), zone)
        val wed = days.first()
        assertEquals(9.0, wed.high!!.median, 1e-9)
        assertEquals(1, wed.high!!.count)
        assertEquals(null, wed.sources.single { it.sourceId == "evening" }.rainMm)
        assertTrue(consensus.disagreements(days, today).isEmpty())
        // Thursday both have every hour, so both count.
        assertEquals(2, days[1].high!!.count)
    }

    @Test fun oneFarOffSourceIsNoDisagreementButAQuietLine() {
        // Six sources with a little rain on Wednesday, one with 8 mm.
        val dry = (1..6).map { i -> source("s$i") { pt(it, temp = 5.0, rain = if (it == 10) 0.1 * (i % 3) else 0.0, wind = 3.0) } }
        val wet = source("gfs") { pt(it, temp = 5.0, rain = if (it in 6..9) 2.0 else 0.0, wind = 3.0) }
        val days = consensus.daily(dry + wet, zone)
        assertTrue(consensus.disagreements(days, today).isEmpty())
        val far = consensus.farOff(days, today)
        assertEquals(1, far.size)
        assertEquals("gfs", far.single().outliers.single().sourceId)
        assertEquals(0.0 to 0.2, far.single().others.getValue(OutlierColumn.RAIN).let { (a, b) -> a to Math.round(b * 10) / 10.0 })
    }

    @Test fun realSplitStaysADisagreementWithoutQuietLine() {
        val wet = (1..3).map { i -> source("w$i") { pt(it, temp = 5.0, rain = if (it in 6..9) 1.0 + i else 0.0) } }
        val dry = (1..3).map { i -> source("d$i") { pt(it, temp = 5.0, rain = 0.0) } }
        val days = consensus.daily(wet + dry, zone)
        assertEquals(listOf(DisagreementKind.RAIN), consensus.disagreements(days, today).map { it.kind })
        assertTrue(consensus.farOff(days, today).isEmpty())
    }
}
