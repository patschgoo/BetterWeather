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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.betterweather.core.model.Location
import app.betterweather.ui.theme.BetterWeatherTheme
import app.betterweather.ui.theme.ThemeChoice
import app.betterweather.widget.WidgetSample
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

    @Test fun buildsHoursDaysAndFlags() {
        assertEquals(24, data.hours.size)
        assertEquals(WidgetSample.start + 4 * 3600L, data.hours.first().time)
        assertEquals(LocalDate.of(2026, 12, 15), data.days.first().date)
        assertTrue(data.days.size in 9..10)
        assertTrue("ECMWF gives no rain chance but the others do", data.hours.all { it.rainChancePct != null })
        // Days the sources disagree on get an amber dot.
        assertEquals(data.flags.map { it.date }.toSet(), data.days.filter { !it.agree }.map { it.date }.toSet())
    }

    private fun render(name: String, theme: ThemeChoice, actions: TodayActions = TodayActions()) {
        rule.setContent {
            BetterWeatherTheme(theme) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.size(390.dp, 844.dp)) { TodayScreen(TodayUiState(munich, loading = false, data = data,
                        labels = WidgetSample.forecasts().associate { it.sourceId to it.label }, zone = WidgetSample.zone), actions) }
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
