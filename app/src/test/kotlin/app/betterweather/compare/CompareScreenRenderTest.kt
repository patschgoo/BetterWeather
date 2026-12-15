package app.betterweather.compare

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.betterweather.core.consensus.Consensus
import app.betterweather.core.model.HourlyPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import app.betterweather.core.model.Location
import app.betterweather.core.model.SourceForecast
import app.betterweather.ui.theme.BetterWeatherTheme
import app.betterweather.ui.theme.ThemeChoice
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

/**
 * Renders the Compare screen off-device in every theme and both spans, so layout crashes
 * show up in CI. PNGs land in app/build/screenshots for a visual check.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class CompareScreenRenderTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val zone = ZoneId.of("Europe/Berlin")
    private val start = ZonedDateTime.of(2026, 12, 15, 18, 0, 0, 0, zone).toEpochSecond()

    private fun sample(): List<SourceForecast> {
        val ids = listOf(
            "open-meteo:ecmwf_ifs025" to "ECMWF", "open-meteo:gfs_seamless" to "GFS", "open-meteo:icon_seamless" to "ICON",
            "open-meteo:meteofrance_seamless" to "Météo-France", "open-meteo:ukmo_seamless" to "UK Met Office",
            "open-meteo:gem_seamless" to "GEM", "open-meteo:jma_seamless" to "JMA", "met-norway" to "MET Norway", "bright-sky" to "DWD (Bright Sky)",
        )
        return ids.mapIndexed { k, (id, label) ->
            val off = (k - 4) * 0.35
            val shift = (k % 5) - 2
            SourceForecast(id, label, id.substringBefore(':'), start, (0 until 240).map { h ->
                val local = (18 + h) % 24
                val gem = id.contains("gem")
                val rainy = h - shift in 32..41 && !gem
                HourlyPoint(
                    time = start + h * 3600L,
                    temperatureC = 2.5 + off + 3.5 * sin((local - 9) / 24.0 * 2 * PI),
                    precipitationProbabilityPct = if (id.contains("ecmwf")) null else if (rainy) 70.0 + k else 8.0,
                    precipitationMm = if (rainy) max(0.0, 0.4 + 0.2 * (k + 1) * sin((h - shift - 32) / 9.0 * PI)) else if (gem && h in 34..35) 0.05 else 0.0,
                    windSpeedMs = 2.0 + k * 0.2 + if (rainy) 2.0 else 0.0,
                    cloudCoverPct = if (rainy) 95.0 else 40.0 + 6 * k,
                )
            })
        }
    }

    private val consensus = Consensus()
    private val days = consensus.daily(sample(), zone)
    private val flags = consensus.disagreements(days, LocalDate.of(2026, 12, 15))

    private fun state(span: Span, selected: String? = null, openDay: LocalDate? = null) = CompareUiState(
        location = Location("Munich", 48.1372, 11.5761, "DE"),
        loading = false,
        hourly = CompareBuilder.hourly(sample(), start + 240),
        daily = CompareBuilder.daily(sample(), zone, LocalDate.of(2026, 12, 15)),
        updatedAt = start + 120, sourceCount = 9, span = span, selected = selected, zone = zone,
        days = days, flags = flags, openDay = openDay,
    )

    private fun render(name: String, theme: ThemeChoice, s: CompareUiState, landscape: Boolean = false) {
        rule.setContent {
            BetterWeatherTheme(theme) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.size(if (landscape) 844.dp else 390.dp, if (landscape) 390.dp else 844.dp)) {
                        CompareScreen(s, landscape, onRefresh = {}, onSpan = {}, onSelect = {})
                    }
                }
            }
        }
        rule.waitForIdle()
        save(name)
    }

    /** Draws the window into a bitmap directly; PixelCopy-based capture hangs under Robolectric. */
    private fun save(name: String) {
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun hourlyLight() = render("compare-48h-light", ThemeChoice.LIGHT, state(Span.HOURS_48, selected = "open-meteo:icon_seamless"))
    @Test fun dailySoftLight() = render("compare-10d-soft", ThemeChoice.SOFT_LIGHT, state(Span.DAYS_10))
    @Test fun dailyNavy() = render("compare-10d-navy", ThemeChoice.NAVY, state(Span.DAYS_10))
    @Test fun hourlyDarkGrey() = render("compare-48h-darkgrey", ThemeChoice.DARK_GREY, state(Span.HOURS_48))
    @Test fun hourlyBlack() = render("compare-48h-black", ThemeChoice.BLACK, state(Span.HOURS_48))
    @Test fun hourlyNavy() = render("compare-48h-navy", ThemeChoice.NAVY, state(Span.HOURS_48))
    @Config(qualifiers = "w844dp-h390dp-land-xhdpi")
    /** Opened from a day in Places: back arrow, a "Thu 17" segment and that day hour by hour. */
    @Test fun dayFromPlaces() {
        val d = LocalDate.of(2026, 12, 17)
        render("compare-day-from-places", ThemeChoice.DARK_GREY,
            state(Span.DAY).copy(location = Location("Lisbon", 38.7251, -9.1498, "PT"), day = d,
                dayData = CompareBuilder.day(sample(), zone, d), fromPlaces = true))
        rule.onNodeWithContentDescription("Back to Places").assertExists()
    }

    @Test fun landscape() = render("compare-48h-landscape", ThemeChoice.LIGHT, state(Span.HOURS_48), landscape = true)

    @Test fun dayTable() {
        rule.setContent {
            BetterWeatherTheme(ThemeChoice.LIGHT) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.size(390.dp, 844.dp)) {
                        DayTable(state(Span.HOURS_48, openDay = LocalDate.of(2026, 12, 17)), onOpenDay = {}, onSelect = {},
                            modifier = Modifier.padding(16.dp))
                    }
                }
            }
        }
        rule.waitForIdle()
        save("compare-day-table")
        rule.onNodeWithText("Consensus").assertExists()
    }

    @Test fun bannerFlagsRainThursdayAndOpensTheDay() {
        assertTrue(flags.toString(), flags.any { it.message == "Models disagree on rain Thursday" })
        var opened: LocalDate? = null
        rule.setContent {
            BetterWeatherTheme(ThemeChoice.LIGHT) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.size(390.dp, 844.dp)) {
                        CompareScreen(state(Span.HOURS_48), false, onRefresh = {}, onSpan = {}, onSelect = {}, onOpenDay = { opened = it })
                    }
                }
            }
        }
        rule.onNodeWithText(flags.first().message).performClick()
        assertEquals(flags.first().date, opened)
    }

    @Test fun creditsDialogOpens() {
        render("compare-base", ThemeChoice.LIGHT, state(Span.HOURS_48))
        rule.onNodeWithContentDescription("More options").performClick()
        rule.onNodeWithText("Data sources and credits").performClick()
        rule.onNodeWithText("Data sources").assertExists()
    }
}
