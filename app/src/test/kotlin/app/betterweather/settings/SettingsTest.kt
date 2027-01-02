package app.betterweather.settings

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.betterweather.core.model.PrecipitationUnit
import app.betterweather.core.model.TemperatureUnit
import app.betterweather.core.model.WindUnit
import app.betterweather.ui.theme.BetterWeatherTheme
import app.betterweather.ui.theme.ThemeChoice
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class SettingsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @After fun reset() = AppSettings.setForTest(SettingsValues())

    private val example = SettingsValues(theme = ThemeChoice.DARK_GREY, notes = NoteSettings(statusBar = true, rainSoon = true, morning = true))

    @Test fun formatsInThePersonsUnits() {
        AppSettings.setForTest(SettingsValues(temperature = TemperatureUnit.FAHRENHEIT, wind = WindUnit.MILES_PER_HOUR,
            rain = PrecipitationUnit.INCHES, clock24 = false))
        assertEquals("68°", Fmt.temp(20.0))
        assertEquals("22 mph", Fmt.wind(10.0))
        assertEquals("0.10 in", Fmt.rain(2.54))
        assertEquals("2:30 PM", Fmt.time(1_765_809_000L, ZoneId.of("UTC")).uppercase().replace("\u202F", " "))
        AppSettings.setForTest(SettingsValues())
        assertEquals("20°", Fmt.temp(20.0))
        assertEquals("36 km/h", Fmt.wind(10.0))
        assertEquals("2.5 mm", Fmt.rain(2.54))
        assertEquals("14:30", Fmt.time(1_765_809_000L, ZoneId.of("UTC")))
    }

    @Test fun rainKeyFollowsTheUnit() {
        val scale = app.betterweather.compare.charts.RainScale.HOURLY
        assertEquals(listOf("0.1", "0.5", "1", "2+"), scale.labels)
        AppSettings.setForTest(SettingsValues(rain = PrecipitationUnit.INCHES))
        assertEquals(listOf(".004", ".02", ".04", ".08+"), scale.labels)
        // The labels say the same amounts as the steps.
        listOf(scale, app.betterweather.compare.charts.RainScale.DAILY).forEach { s ->
            s.thresholds.zip(s.labels).forEach { (mm, l) -> assertEquals(mm / 25.4, l.removeSuffix("+").toDouble(), mm / 25.4 * 0.06) }
        }
    }

    @Test fun keepsOnlySourcesThatAreOn() {
        val all = app.betterweather.widget.WidgetSample.forecasts()
        AppSettings.setForTest(SettingsValues(sourcesOff = setOf("open-meteo:jma_seamless")))
        assertEquals(all.size - all.count { it.sourceId == "open-meteo:jma_seamless" }, AppSettings.keep(all).size)
        AppSettings.setForTest(SettingsValues(sourcesOff = all.map { it.sourceId }.toSet()))
        assertEquals("never empty", all.size, AppSettings.keep(all).size)
    }

    private fun render(name: String, start: SettingsValues, page: SettingsPage, theme: ThemeChoice = ThemeChoice.DARK_GREY,
                       accuracy: SourcesAccuracy? = null) {
        rule.setContent {
            var values by androidx.compose.runtime.remember { mutableStateOf(start) }
            var p by androidx.compose.runtime.remember { mutableStateOf(page) }
            BetterWeatherTheme(theme) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.size(390.dp, 844.dp)) {
                        SettingsScreen(values, p, onPage = { p = it }, onChange = { f -> values = f(values) }, version = "0.12", accuracy = accuracy)
                    }
                }
            }
        }
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        File(File("build/screenshots").apply { mkdirs() }, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun mainPage() {
        render("settings-main", example, SettingsPage.MAIN)
        rule.onNodeWithText("3 of 5 on").performClick()
        rule.onNodeWithText("Rain heads-up").assertExists()
    }

    @Test fun mainPageLight() = render("settings-main-light", example.copy(theme = ThemeChoice.LIGHT), SettingsPage.MAIN, ThemeChoice.LIGHT)

    @Test fun notifications() = render("settings-notifications", example, SettingsPage.NOTIFICATIONS)

    @Test fun sources() {
        render("settings-sources", example.copy(sourcesOff = setOf("open-meteo:jma_seamless")), SettingsPage.SOURCES)
        rule.onNodeWithContentDescription("ECMWF").assertExists()
    }

    @Test fun lastSourceStaysOn() {
        render("settings-sources-one", example.copy(sourcesOff = SOURCES.map { it.first }.toSet() - "met-norway"), SettingsPage.SOURCES)
        rule.onNodeWithContentDescription("MET Norway").assertIsNotEnabled()
    }

    @Test fun sourcesMeasured() {
        AppSettings.setForTest(example)
        render("settings-sources-measured", example, SettingsPage.SOURCES, accuracy = SettingsSamples.accuracy)
        rule.onNodeWithText("±0.8° · rain right 9 of 10 · counts fully").assertExists()
        rule.onNodeWithText("±1.9° · rain right 7 of 10 · counts less").assertExists()
        rule.onNodeWithText("Still measuring · 2 of 3 days").assertExists()
        rule.onNodeWithText("Each source is checked", substring = true).assertExists()
        // Switched off: back to the fixed rule, no accuracy lines.
        rule.onNodeWithContentDescription("Count accurate sources more").performClick()
        rule.onNodeWithText("±0.8° · rain right 9 of 10 · counts fully").assertDoesNotExist()
    }

    @Test fun measuredWeightsOffDropsThem() {
        val all = app.betterweather.widget.WidgetSample.forecasts().map { it.copy(skillWeight = 0.5) }
        AppSettings.setForTest(SettingsValues())
        assertEquals(0.5, AppSettings.keep(all).first().weightAt(0), 1e-9)
        AppSettings.setForTest(SettingsValues(measuredWeights = false))
        assertTrue(AppSettings.keep(all).all { it.skillWeight == null })
    }

    @Test fun about() = render("settings-about", example, SettingsPage.ABOUT)
}
