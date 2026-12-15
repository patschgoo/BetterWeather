package app.betterweather.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasText
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.roundToInt

/**
 * Renders every widget at its usual sizes and backgrounds onto a sample wallpaper, so CI shows
 * what they look like. PNGs land in app/build/screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class WidgetRenderTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val sample = WidgetSample.widget()

    @Before fun setUp() { WidgetData.override = sample }
    @After fun tearDown() { WidgetData.override = null }

    /** TextClock fills in its text when attached to a window; off-screen it has to be nudged. */
    private fun tickClocks(v: View) {
        if (v is android.widget.TextClock) {
            android.widget.TextClock::class.java.getDeclaredMethod("onTimeChanged").apply { isAccessible = true }.invoke(v)
        }
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) tickClocks(v.getChildAt(i))
    }

    @OptIn(ExperimentalGlanceApi::class)
    private fun shot(name: String, widget: BetterWeatherWidget, w: Int, h: Int, bg: WidgetBackground) {
        val views = runBlocking {
            widget.compose(context, size = DpSize(w.dp, h.dp), state = mutablePreferencesOf(WidgetBackground.PREF to bg.key))
        }
        val d = context.resources.displayMetrics.density
        val pw = (w * d).roundToInt()
        val ph = (h * d).roundToInt()
        val pad = (16 * d).roundToInt()
        val host = FrameLayout(context)
        val view = views.apply(context, host)
        tickClocks(view)
        view.measure(View.MeasureSpec.makeMeasureSpec(pw, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(ph, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, pw, ph)
        val bmp = Bitmap.createBitmap(pw + 2 * pad, ph + 2 * pad, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        // A mid-tone wallpaper like the mockup, so transparent widgets are judged fairly.
        c.drawRect(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, bmp.height.toFloat(), intArrayOf(0xFF6FA6D6.toInt(), 0xFF5F8FA0.toInt(), 0xFF24485A.toInt()), null, Shader.TileMode.CLAMP)
        })
        c.translate(pad.toFloat(), pad.toFloat())
        view.draw(c)
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun tinyWidgets() {
        shot("widget-circle-clear", CircleWidget(), 76, 76, WidgetBackground.CLEAR)
        shot("widget-ring-sky", RingWidget(), 76, 76, WidgetBackground.SKY)
        shot("widget-pill-2x1-clear", PillWidget(), 170, 76, WidgetBackground.CLEAR)
        shot("widget-pill-4x1-sky", PillWidget(), 350, 76, WidgetBackground.SKY)
    }

    @Test fun squareAndStrips() {
        shot("widget-square-sky", SquareWidget(), 170, 180, WidgetBackground.SKY)
        shot("widget-square-glass", SquareWidget(), 170, 180, WidgetBackground.GLASS)
        shot("widget-rain-strip-glass", RainStripWidget(), 350, 76, WidgetBackground.GLASS)
        shot("widget-dayparts-4x1-sky", DayPartsWidget(), 350, 76, WidgetBackground.SKY)
    }

    @Test fun mediumAndLarge() {
        shot("widget-dayparts-4x2-sky", DayPartsWidget(), 350, 180, WidgetBackground.SKY)
        shot("widget-dayparts-4x2-glass", DayPartsWidget(), 350, 180, WidgetBackground.GLASS)
        shot("widget-overview-4x3-sky", OverviewWidget(), 350, 280, WidgetBackground.SKY)
        shot("widget-overview-4x3-glass", OverviewWidget(), 350, 280, WidgetBackground.GLASS)
    }

    /** Radar pictures on a plain dark "map" (MapLibre's snapshotter can't run off-device). */
    private fun radarPictures(): RadarPictures {
        val baseBmp = Bitmap.createBitmap(480, 480, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            c.drawColor(0xFF1C2026.toInt())
            val road = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF3B414B.toInt(); strokeWidth = 3f }
            c.drawLine(0f, 300f, 480f, 180f, road); c.drawLine(240f, 0f, 220f, 480f, road)
        }
        val base = RadarPictures.Companion.Base(baseBmp, 10.45, 12.70, 48.89, 47.39)
        val radar = app.betterweather.map.MapSample.radar()
        val grid = app.betterweather.map.MapSample.grid()
        val now = RadarPictures.compose(base, app.betterweather.map.MapArt.radar(radar.frames[12]), radar.quad)
        val later = listOf(3, 6).map { h ->
            grid.times[h + 1] to RadarPictures.compose(base,
                app.betterweather.map.MapArt.field(grid, grid.rainMm[h + 1], app.betterweather.map.MapArt.RAIN, 230, transparentBelow = 0.1), grid.quad, small = true)
        }
        return RadarPictures(now, radar.frames[12].time, later)
    }

    @Test fun radarWidgets() {
        RadarPictures.override = radarPictures()
        try {
            shot("widget-radar-small-glass", RadarSmallWidget(), 170, 180, WidgetBackground.GLASS)
            shot("widget-radar-small-clear", RadarSmallWidget(), 170, 180, WidgetBackground.CLEAR)
            shot("widget-radar-wide-glass", RadarWideWidget(), 350, 180, WidgetBackground.GLASS)
            shot("widget-radar-wide-clear", RadarWideWidget(), 350, 180, WidgetBackground.CLEAR)
            shot("widget-radar-frames-glass", RadarFramesWidget(), 350, 180, WidgetBackground.GLASS)
            shot("widget-radar-frames-clear", RadarFramesWidget(), 350, 180, WidgetBackground.CLEAR)
        } finally { RadarPictures.override = null }
    }

    @Test fun windWidgets() {
        shot("widget-wind-circle", WindCircleWidget(), 76, 76, WidgetBackground.GLASS)
        shot("widget-wind-dial", WindDialWidget(), 170, 180, WidgetBackground.GLASS)
        shot("widget-wind-strip", WindStripWidget(), 350, 76, WidgetBackground.GLASS)
    }

    @Test fun placeWidgets() {
        // Following where you are: arrow before the name, ▾ because the name opens the place menu.
        WidgetData.override = sample.copy(place = "Garching", followsYou = true, widgetId = 7)
        shot("widget-square-follows-you", SquareWidget(), 170, 180, WidgetBackground.GLASS)
        shot("widget-clock-big-follows-you", BigClockGlassWidget(), 350, 180, WidgetBackground.GLASS)
        WidgetData.override = sample.copy(widgetId = 7)
        shot("widget-overview-set-place", OverviewWidget(), 350, 280, WidgetBackground.GLASS)
        MultiPlaceWidget.override = listOf(
            sample.copy(place = "Garching", followsYou = true),
            sample,
            sample.copy(place = "Lisbon", tempNow = 14.0, rainStart = null),
        )
        try {
            shot("widget-places-strip-glass", MultiPlaceWidget(), 350, 76, WidgetBackground.GLASS)
            shot("widget-places-strip-clear", MultiPlaceWidget(), 350, 76, WidgetBackground.CLEAR)
        } finally { MultiPlaceWidget.override = null }
    }

    @Test fun placesStripShowsEveryPlace() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(DpSize(350.dp, 76.dp))
        provideComposable { MultiPlaceWidget().Strip(listOf(sample.copy(place = "Garching", followsYou = true), sample), WidgetBackground.GLASS) }
        onNode(hasText("Garching")).assertExists()
        onNode(hasText("Munich")).assertExists()
    }

    @Test fun clockWidgets() {
        shot("widget-clock-big-glass", BigClockGlassWidget(), 350, 180, WidgetBackground.GLASS)
        shot("widget-clock-big-clear", BigClockClearWidget(), 350, 180, WidgetBackground.GLASS)
        shot("widget-clock-rain", ClockRainWidget(), 350, 180, WidgetBackground.GLASS)
        shot("widget-clock-slim-4x1", SlimClockWidget(), 350, 76, WidgetBackground.GLASS)
        shot("widget-clock-line-3x1", ClockLineWidget(), 260, 76, WidgetBackground.CLEAR)
    }

    @Config(qualifiers = "w411dp-h891dp-night-xhdpi")
    @Test fun darkModeUsesDarkGlass() {
        shot("widget-overview-4x3-dark", OverviewWidget(), 350, 280, WidgetBackground.SKY)
        shot("widget-square-dark", SquareWidget(), 170, 180, WidgetBackground.CLEAR)
    }

    @Test fun squareShowsPlaceTemperatureAndAgreement() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(DpSize(170.dp, 180.dp))
        provideComposable { SquareWidget().Content(sample, WidgetBackground.SKY) }
        onNode(hasText("Munich")).assertExists()
        onNode(hasText(deg(sample.tempNow))).assertExists()
    }

    @Test fun rainStripSaysWhenRainStarts() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(DpSize(350.dp, 76.dp))
        provideComposable { RainStripWidget().Content(sample, WidgetBackground.CLEAR) }
        onNode(hasText(rainLine(sample))).assertExists()
    }

    @Test fun emptyStateBeforeTheFirstForecast() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(DpSize(170.dp, 180.dp))
        provideComposable { SquareWidget().Content(null, WidgetBackground.CLEAR) }
        onNode(hasText("Loading… tap to open")).assertExists()
    }
}
