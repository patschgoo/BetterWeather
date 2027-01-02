package app.betterweather.today

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.betterweather.core.model.Location
import app.betterweather.ui.theme.BetterWeatherTheme
import app.betterweather.ui.theme.ThemeChoice
import app.betterweather.widget.WidgetSample
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class TodayTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val munich = Location("Munich", 48.1372, 11.5761, "DE")
    /** Tuesday 22:00: rain from Thursday morning, which GEM misses. */
    private val data = TodayBuilder.build("Munich", WidgetSample.forecasts(), WidgetSample.start + 4 * 3600L, WidgetSample.zone)

    @Test fun savedForecastSaysHowOldItIs() {
        val at = WidgetSample.start
        assertEquals("18:00", updatedLabel(at, at + 3600, WidgetSample.zone))
        assertTrue(updatedLabel(at, at + 20 * 3600, WidgetSample.zone).let { it.endsWith(" 18:00") && it.length > 6 })
    }

    @Test fun savedForecastShowsWhileLoading() {
        rule.setContent {
            BetterWeatherTheme(ThemeChoice.NAVY) {
                TodayScreen(TodayUiState(munich, loading = true, data = data, zone = WidgetSample.zone), TodayActions(), now = data.now.updatedAt)
            }
        }
        rule.onNodeWithText("As of " + updatedLabel(data.now.updatedAt, data.now.updatedAt, WidgetSample.zone)).assertExists()
        rule.onAllNodesWithText("Today").onFirst().assertExists()
    }

    @Test fun backReturnsToTodayAfterTheScreensOwnBack() {
        var tab by androidx.compose.runtime.mutableStateOf(app.betterweather.Tab.MAP)
        var inner by androidx.compose.runtime.mutableStateOf(false)
        rule.setContent {
            app.betterweather.BackToToday(tab) { tab = app.betterweather.Tab.TODAY }
            if (tab == app.betterweather.Tab.SETTINGS) androidx.activity.compose.BackHandler(inner) { inner = false }
        }
        fun back() = rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        back(); rule.waitForIdle()
        assertEquals(app.betterweather.Tab.TODAY, tab)
        tab = app.betterweather.Tab.SETTINGS; inner = true; rule.waitForIdle()
        back(); rule.waitForIdle()
        assertEquals(app.betterweather.Tab.SETTINGS, tab)
        back(); rule.waitForIdle()
        assertEquals(app.betterweather.Tab.TODAY, tab)
        back(); rule.waitForIdle()
        assertTrue(rule.activity.isFinishing)
    }

    @Test fun buildsHoursDaysAndFlags() {
        assertEquals(24, data.hours.size)
        assertEquals(WidgetSample.start + 4 * 3600L, data.hours.first().time)
        assertEquals(LocalDate.of(2026, 12, 15), data.days.first().date)
        assertTrue(data.days.size in 9..10)
        assertTrue("ECMWF gives no rain chance but the others do", data.hours.all { it.rainChancePct != null })
        // Days the sources disagree on get an amber dot.
        assertEquals(data.flags.map { it.date }.toSet(), data.days.filter { !it.agree }.map { it.date }.toSet())
    }

    /** Wednesday noon at Munich's coordinates: sunset and sunrise within the hours, and the day's light. */
    private val sunNow = WidgetSample.start + 18 * 3600L
    private val withSun = TodayBuilder.build("Munich", WidgetSample.forecasts(), sunNow, WidgetSample.zone, where = munich)

    @Test fun lightTimesForThePlace() {
        val l = withSun.light!!
        assertTrue(l.firstLight!! < l.light!! && l.light!! < l.sunrise!! && l.sunrise!! < l.sunset!!)
        assertTrue(l.sunset!! < l.dark!! && l.dark!! < l.fullyDark!!)
        assertEquals(listOf(false, true), withSun.sunEvents.map { it.sunrise })
        assertEquals(24 * 3600L, withSun.dayLength)
    }

    @Test fun tappingTheSunLineOpensIt() {
        var taps = 0
        render("today-sun-line", ThemeChoice.NAVY, TodayActions(onSunToggle = { taps++ }), withSun, SunView(app.betterweather.settings.SunStyle.LINE))
        // The sky card comes before the hours (whose sunset marker shows the same time).
        rule.onAllNodesWithText(app.betterweather.settings.Fmt.time(withSun.light!!.sunset!!, WidgetSample.zone), useUnmergedTree = true).onFirst().performClick()
        assertEquals(1, taps)
    }

    @Test fun sunStyles() {
        // One picture per style, open, on the navy theme (as on the person's phone).
        render("today-sun-line-open", ThemeChoice.NAVY, data = withSun, sun = SunView(app.betterweather.settings.SunStyle.LINE, true))
    }
    @Test fun sunBar() = render("today-sun-bar-open", ThemeChoice.NAVY, data = withSun, sun = SunView(app.betterweather.settings.SunStyle.BAR, true))
    @Test fun sunArc() = render("today-sun-arc", ThemeChoice.NAVY, data = withSun, sun = SunView(app.betterweather.settings.SunStyle.ARC, false))
    @Test fun sunCards() = render("today-sun-cards-open", ThemeChoice.NAVY, data = withSun, sun = SunView(app.betterweather.settings.SunStyle.TILES, true))

    private fun render(name: String, theme: ThemeChoice, actions: TodayActions = TodayActions(), data: TodayData = this.data, sun: SunView = SunView()) {
        rule.setContent {
            BetterWeatherTheme(theme) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.size(390.dp, 844.dp)) { TodayScreen(TodayUiState(munich, loading = false, data = data,
                        labels = WidgetSample.forecasts().associate { it.sourceId to it.label }, zone = WidgetSample.zone), actions, sun, sunNow) }
                }
            }
        }
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        File(File("build/screenshots").apply { mkdirs() }, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun darkGrey() {
        var opened: Pair<Location, LocalDate>? = null
        render("today-darkgrey", ThemeChoice.DARK_GREY, TodayActions(onDay = { l, d -> opened = l to d }))
        rule.onNodeWithText("Today").performClick()
        assertEquals(munich to LocalDate.of(2026, 12, 15), opened)
    }

    @Test fun light() = render("today-light", ThemeChoice.LIGHT)
}
