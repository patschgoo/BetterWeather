package app.betterweather.changes

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.test.core.app.ApplicationProvider
import androidx.glance.appwidget.compose
import app.betterweather.compare.CompareBuilder
import app.betterweather.compare.CompareSample
import app.betterweather.compare.CompareScreen
import app.betterweather.compare.Span
import app.betterweather.core.model.Condition
import app.betterweather.core.model.Location
import app.betterweather.settings.AppSettings
import app.betterweather.settings.I18n
import app.betterweather.settings.Lang
import app.betterweather.settings.SettingsPage
import app.betterweather.settings.SettingsScreen
import app.betterweather.settings.SettingsValues
import app.betterweather.today.TodayActions
import app.betterweather.today.TodayBuilder
import app.betterweather.today.TodayScreen
import app.betterweather.today.TodayUiState
import app.betterweather.ui.theme.BetterWeatherTheme
import app.betterweather.ui.theme.ThemeChoice
import app.betterweather.widget.ChangesWidget
import app.betterweather.widget.WidgetBackground
import app.betterweather.widget.WidgetData
import app.betterweather.widget.WidgetForecastBuilder
import app.betterweather.widget.WidgetSample
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * What changed since yesterday, drawn in German on the navy theme (as on the person's phone): the line on Today, the
 * card on a Compare day, the Settings rows, the changes widget and the expanded notification. PNGs land in
 * app/build/screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class ChangesRenderTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val zone = WidgetSample.zone
    private val forecasts = WidgetSample.forecasts()
    /** Wednesday 10:00; Thursday's rain was not in yesterday's forecast, and Friday night was 3° milder. */
    private val now = WidgetSample.start + 16 * 3600L
    private val thursday = LocalDate.of(2026, 12, 17)
    private val place = Location("Obertattenbach", 48.464, 13.063, "DE")

    private fun view(): ChangeView {
        val after = ChangeRules.snapshot(forecasts, now, zone)
        val before = after.copy(takenAt = now - 86_400, hours = after.hours.map { h ->
            val d = java.time.Instant.ofEpochSecond(h.time).atZone(zone).toLocalDate()
            when (d) {
                thursday -> h.copy(rainMm = 0.0, condition = Condition.PARTLY_CLOUDY, wetSources = 1)
                thursday.plusDays(1) -> h.copy(tempC = h.tempC?.plus(3.0))
                else -> h
            }
        })
        val changes = ChangeRules.changes(before, after, now, zone)
        return ChangeView(changes, before, after, zone)
    }

    @Before fun german() {
        AppSettings.setForTest(SettingsValues(theme = ThemeChoice.NAVY, changes = ChangeSettings(on = true,
            plans = listOf(Plan("p", "Spaziergang", LocalDate.now().plusDays(1), 13 * 60, 15 * 60)))))
        I18n.override = Lang.DE
    }
    @After fun reset() { I18n.override = null; WidgetData.override = null }

    private fun save(name: String) {
        rule.waitForIdle()
        val v = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        File(File("build/screenshots").apply { mkdirs() }, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun thereAreChanges() {
        val v = view()
        assertTrue(v.changes.toString(), v.changes.any { it.date == thursday && it.kind == ChangeKind.RAIN && it.worse == true })
    }

    @Test fun todayLine() {
        val data = TodayBuilder.build("Obertattenbach", forecasts, now, zone, where = place)
        rule.setContent {
            BetterWeatherTheme(ThemeChoice.NAVY) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.size(390.dp, 844.dp)) {
                        TodayScreen(TodayUiState(place, loading = false, data = data, zone = zone, changes = view()), TodayActions(), now = now)
                    }
                }
            }
        }
        save("changes-today-line-de")
        rule.onNodeWithText("Seit gestern", substring = true).assertExists()
    }

    @Test fun compareDay() {
        val s = CompareSample.state(Span.DAY).copy(location = place, day = thursday, fromPlaces = true,
            dayData = CompareBuilder.day(CompareSample.sample(), zone, thursday), changes = view())
        rule.setContent {
            BetterWeatherTheme(ThemeChoice.NAVY) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.size(390.dp, 1300.dp)) { CompareScreen(s, false, onRefresh = {}, onSpan = {}, onSelect = {}) }
                }
            }
        }
        save("changes-compare-day-de")
        rule.onNodeWithText("Was sich seit gestern geändert hat").assertExists()
    }

    @Test fun settings() {
        rule.setContent {
            BetterWeatherTheme(ThemeChoice.NAVY) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.size(390.dp, 1400.dp)) {
                        SettingsScreen(AppSettings.current, SettingsPage.NOTIFICATIONS, onPage = {}, onChange = {})
                    }
                }
            }
        }
        save("changes-settings-de")
        rule.onNodeWithText("Wenn sich die Vorhersage ändert").assertExists()
        rule.onNodeWithText("Spaziergang").assertExists()
    }

    @OptIn(androidx.glance.ExperimentalGlanceApi::class)
    @Test fun widget() {
        val context: Context = ApplicationProvider.getApplicationContext()
        WidgetData.override = WidgetForecastBuilder.build("Obertattenbach", forecasts, now, zone, where = place).copy(changes = view())
        // The English glass one is the picture in the phone's widget picker (docs/store/make_images.py).
        listOf(Triple("changes-widget-glass-de", WidgetBackground.GLASS, Lang.DE), Triple("changes-widget-sky-de", WidgetBackground.SKY, Lang.DE),
            Triple("widget-changes-glass", WidgetBackground.GLASS, null)).forEach { (name, bg, lang) ->
            I18n.override = lang
            val views = runBlocking { ChangesWidget().compose(context, size = DpSize(350.dp, 180.dp), state = mutablePreferencesOf(WidgetBackground.PREF to bg.key)) }
            val d = context.resources.displayMetrics.density
            val (pw, ph, pad) = Triple((350 * d).roundToInt(), (180 * d).roundToInt(), (16 * d).roundToInt())
            val host = FrameLayout(context)
            val v = views.apply(context, host)
            v.measure(View.MeasureSpec.makeMeasureSpec(pw, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(ph, View.MeasureSpec.EXACTLY))
            v.layout(0, 0, pw, ph)
            val bmp = Bitmap.createBitmap(pw + 2 * pad, ph + 2 * pad, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawColor(0xFF5F8FA0.toInt())
            c.translate(pad.toFloat(), pad.toFloat())
            v.draw(c)
            File(File("build/screenshots").apply { mkdirs() }, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun expandedNotification() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val v = view()
        val c = v.changes.first { it.date == thursday && it.kind == ChangeKind.RAIN }
        val note = ChangeNotes.single(c, v.today, zone)
        val rv = app.betterweather.notes.Notes.beforeAfter(context, note)
        val d = context.resources.displayMetrics.density
        val w = (360 * d).roundToInt()
        val host = FrameLayout(context)
        val view = rv.apply(context, host)
        view.measure(View.MeasureSpec.makeMeasureSpec(w - (32 * d).roundToInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val bmp = Bitmap.createBitmap(w, view.measuredHeight + (32 * d).roundToInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(0xFFF2F0F4.toInt())
        canvas.translate(16 * d, 16 * d)
        view.draw(canvas)
        File(File("build/screenshots").apply { mkdirs() }, "changes-notification-de.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(note.title, note.title.contains("Regen"))
    }
}
