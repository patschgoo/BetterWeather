package app.betterweather.compare

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import app.betterweather.core.consensus.Consensus
import app.betterweather.core.consensus.ConsensusDay
import app.betterweather.core.consensus.DailySummary
import app.betterweather.core.consensus.Stats
import app.betterweather.core.model.Location
import app.betterweather.settings.AppSettings
import app.betterweather.settings.I18n
import app.betterweather.settings.Lang
import app.betterweather.settings.SettingsValues
import app.betterweather.ui.theme.BetterWeatherTheme
import app.betterweather.ui.theme.ThemeChoice
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** The person's Monday 21 and Thursday 24 December in Obertattenbach: which cells are marked and the quiet line. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class OutlierRenderTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() { I18n.override = null; AppSettings.setForTest(SettingsValues()) }

    private val today = LocalDate.of(2026, 12, 18)
    private val ids = listOf("open-meteo:ecmwf_ifs025", "open-meteo:gfs_seamless", "open-meteo:icon_seamless", "open-meteo:meteofrance_seamless",
        "open-meteo:ukmo_seamless", "open-meteo:gem_seamless", "open-meteo:jma_seamless", "met-norway", "bright-sky")

    /** Rows of high, low, rain, wind km/h in [ids] order; null for a missing source or value. */
    private fun day(date: LocalDate, rows: List<List<Double?>?>): ConsensusDay {
        val s = ids.zip(rows).mapNotNull { (id, r) -> r?.let { DailySummary(id, id, date, it[0], it[1], it[2], null, it[3]?.div(3.6), 24) } }
        fun st(f: (DailySummary) -> Double?) = Stats.of(s.mapNotNull(f))
        return ConsensusDay(date, st { it.highC }, st { it.lowC }, st { it.rainMm }, null, st { it.maxWindMs }, s)
    }
    private val n: Double? = null
    private val monday = day(LocalDate.of(2026, 12, 21), listOf(listOf(6.0, 0.0, 0.9, 14.0), listOf(4.0, 3.0, 11.4, 15.0), listOf(6.0, 3.0, 6.3, 8.0),
        listOf(6.0, 1.0, 0.3, 9.0), listOf(4.0, 1.0, 1.2, 13.0), listOf(4.0, -1.0, 0.0, 10.0), listOf(4.0, 0.0, 0.9, 6.0), listOf(n, n, 1.2, n), listOf(5.0, 2.0, 4.2, 9.0)))
    private val thursday = day(LocalDate.of(2026, 12, 24), listOf(listOf(4.0, 0.0, 5.4, 17.0), listOf(4.0, 2.0, 7.5, 25.0), listOf(4.0, 0.0, 0.5, 8.0),
        null, listOf(2.0, -1.0, 0.0, 5.0), listOf(3.0, -2.0, 0.3, 10.0), listOf(2.0, 0.0, 0.4, 5.0), listOf(n, n, 0.5, n), listOf(4.0, 1.0, 0.0, 11.0)))

    private fun state(open: LocalDate) = CompareUiState(location = Location("Obertattenbach", 48.464, 13.063, "DE"), loading = false,
        zone = ZoneId.of("Europe/Berlin"), days = listOf(monday, thursday), openDay = open,
        farOff = Consensus().farOff(listOf(monday, thursday), today))

    private fun render(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        rule.setContent {
            BetterWeatherTheme(ThemeChoice.NAVY) {
                Surface(color = MaterialTheme.colorScheme.surface) { Box(Modifier.size(390.dp, 844.dp)) { content() } }
            }
        }
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        File(File("build/screenshots").apply { mkdirs() }, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun bothDaysAreOnlyFarOffNoDisagreement() {
        val c = Consensus()
        assertEquals(emptyList<Any>(), c.disagreements(listOf(monday, thursday), today).filter { it.kind == app.betterweather.core.consensus.DisagreementKind.RAIN })
        assertEquals(listOf(monday.date, thursday.date), c.farOff(listOf(monday, thursday), today).map { it.date })
    }

    @Test fun thursdayGermanWithArrows() {
        I18n.override = Lang.DE
        AppSettings.setForTest(SettingsValues(outlierArrows = true))
        render("outliers-thursday-de-arrows") { DayTable(state(thursday.date), onOpenDay = {}, onSelect = {}, modifier = Modifier.padding(16.dp)) }
        rule.onNodeWithText("Markiert: weit weg von den übrigen Quellen (▲ mehr, ▼ weniger)").assertExists()
    }

    @Test fun mondayGerman() {
        I18n.override = Lang.DE
        render("outliers-monday-de") { DayTable(state(monday.date), onOpenDay = {}, onSelect = {}, modifier = Modifier.padding(16.dp)) }
        rule.onNodeWithText("Markiert: weit weg von den übrigen Quellen").assertExists()
    }

    @Test fun quietLineGerman() {
        I18n.override = Lang.DE
        val s = state(monday.date)
        render("outliers-quiet-line-de") { Column(Modifier.padding(16.dp)) { FarOffNote(s.farOff, { id -> app.betterweather.ui.theme.SourceColors.shortName(id, id) }, {}) } }
    }
}
