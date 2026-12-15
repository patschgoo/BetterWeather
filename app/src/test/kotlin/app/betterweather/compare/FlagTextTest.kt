package app.betterweather.compare

import app.betterweather.core.consensus.Consensus
import app.betterweather.core.consensus.DisagreementKind
import app.betterweather.core.model.HourlyPoint
import app.betterweather.core.model.SourceForecast
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class FlagTextTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val today = LocalDate.of(2026, 12, 15)
    private val thursday = ZonedDateTime.of(2026, 12, 17, 0, 0, 0, 0, zone).toEpochSecond()

    /** A source with 24 hours on Thursday, [rainMm] spread evenly, constant [tempC] and [windMs]. */
    private fun src(id: String, rainMm: Double, tempC: Double = 5.0, windMs: Double = 3.0, chance: Double? = null) =
        SourceForecast(id, id.uppercase(), "p", 0, (0 until 24).map {
            HourlyPoint(thursday + it * 3600L, temperatureC = tempC + if (it == 14) 2.0 else 0.0,
                precipitationMm = rainMm / 24, windSpeedMs = windMs, precipitationProbabilityPct = chance)
        })

    private fun flagFor(sources: List<SourceForecast>, kind: DisagreementKind): String {
        val c = Consensus()
        val days = c.daily(sources, zone)
        val flag = c.disagreements(days, today).first { it.kind == kind }
        return FlagText.detail(flag, days.first { it.date == flag.date }, name = { it.uppercase() })
    }

    @Test fun rainMajorityWetOneDry() {
        val s = (1..8).map { src("s$it", 4.0 + it) } + src("gem", 0.1)
        assertEquals("Eight sources expect 5 to 12 mm, GEM only 0.1 mm.", flagFor(s, DisagreementKind.RAIN))
    }

    @Test fun rainMajorityDryOneWet() {
        val s = listOf(src("a", 0.0), src("b", 0.1), src("c", 6.0))
        assertEquals("A and B almost none, C expects 6 mm.", flagFor(s, DisagreementKind.RAIN))
    }

    @Test fun rainChanceOnly() {
        val s = listOf(src("a", 0.5, chance = 10.0), src("b", 0.5, chance = 80.0))
        assertEquals("Rain chance from 10% (A) to 80% (B).", flagFor(s, DisagreementKind.RAIN))
    }

    @Test fun highsNamedWithSources() {
        val s = listOf(src("a", 0.0, tempC = 3.0), src("b", 0.0, tempC = 10.0))
        assertEquals("Highs range from 5° (A) to 12° (B).", flagFor(s, DisagreementKind.TEMPERATURE))
    }

    @Test fun windInKmh() {
        val s = listOf(src("a", 0.0, windMs = 2.0), src("b", 0.0, windMs = 10.0))
        assertEquals("Strongest wind from 7 km/h (A) to 36 km/h (B).", flagFor(s, DisagreementKind.WIND))
    }

    @Test fun outliersAreTheMinority() {
        val c = Consensus()
        val s = (1..3).map { src("s$it", 5.0) } + src("gem", 0.0)
        val day = c.daily(s, zone).first()
        assertEquals(setOf("gem"), FlagText.rainOutliers(day))
    }
}
