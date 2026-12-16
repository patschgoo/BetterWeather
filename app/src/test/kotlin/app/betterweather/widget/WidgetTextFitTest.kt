package app.betterweather.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.appwidget.compose
import androidx.test.core.app.ApplicationProvider
import app.betterweather.FitCheck
import app.betterweather.settings.I18n
import app.betterweather.settings.Lang
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

/**
 * Lays out every widget design at the smallest size a launcher gives it and at the usual size, in every language,
 * and fails if any text is cut off or a word is broken in the middle.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class WidgetTextFitTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val sample = WidgetSample.widget()

    @Before fun setUp() {
        WidgetData.override = sample.copy(widgetId = 7, warning = true)
        MultiPlaceWidget.override = listOf(sample.copy(place = "Garching", followsYou = true), sample, sample.copy(place = "Lisbon", tempNow = 14.0, rainStart = null))
        RadarPictures.override = pictures()
    }

    @After fun tearDown() {
        WidgetData.override = null; MultiPlaceWidget.override = null; RadarPictures.override = null; I18n.override = null
    }

    private fun pictures(): RadarPictures {
        val base = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888).apply { Canvas(this).drawColor(0xFF1C2026.toInt()) }
        val radar = app.betterweather.map.MapSample.radar()
        val grid = app.betterweather.map.MapSample.grid()
        val b = RadarPictures.Companion.Base(base, 10.45, 12.70, 48.89, 47.39)
        val now = RadarPictures.compose(b, app.betterweather.map.MapArt.radar(radar.frames[12]), radar.quad)
        val later = listOf(3, 6).map { h ->
            grid.times[h + 1] to RadarPictures.compose(b, app.betterweather.map.MapArt.field(grid, grid.rainMm[h + 1], app.betterweather.map.MapArt.RAIN, 230, transparentBelow = 0.1), grid.quad, small = true)
        }
        return RadarPictures(now, radar.frames[12].time, later)
    }

    /** Each design at its smallest size and at the size of a usual 5-column phone grid. */
    private val cases: List<Triple<String, BetterWeatherWidget, DpSize>> = buildList {
        val usualW = listOf(76.dp, 170.dp, 260.dp, 350.dp)
        val usualH = listOf(76.dp, 180.dp, 280.dp)
        WidgetFamily.entries.flatMap { it.designs }.forEach { d ->
            add(Triple("${d.id} smallest", d.widget(), DpSize(d.minW, d.minH)))
            add(Triple("${d.id} usual", d.widget(), DpSize(usualW[d.cols - 1].coerceAtMost(d.maxW), usualH[d.rows - 1].coerceAtMost(d.maxH))))
        }
        add(Triple("places strip smallest", MultiPlaceWidget(), DpSize(290.dp, 40.dp)))
        add(Triple("places strip usual", MultiPlaceWidget(), DpSize(350.dp, 76.dp)))
    }

    @OptIn(ExperimentalGlanceApi::class)
    private fun lay(widget: BetterWeatherWidget, size: DpSize): View {
        val views = runBlocking {
            widget.compose(context, size = size, state = mutablePreferencesOf(WidgetBackground.PREF to WidgetBackground.GLASS.key))
        }
        val d = context.resources.displayMetrics.density
        val view = views.apply(context, FrameLayout(context))
        view.measure(View.MeasureSpec.makeMeasureSpec((size.width.value * d).roundToInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((size.height.value * d).roundToInt(), View.MeasureSpec.EXACTLY))
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        return view
    }

    private fun texts(v: View): List<TextView> = when {
        v.visibility != View.VISIBLE -> emptyList()
        v is TextView -> listOf(v)
        v is ViewGroup -> (0 until v.childCount).flatMap { texts(v.getChildAt(it)) }
        else -> emptyList()
    }

    private fun problems(tv: TextView): List<String> {
        val layout = tv.layout ?: return emptyList()
        val text = layout.text.toString()
        if (text.isBlank()) return emptyList()
        val sp = tv.textSize / (tv.resources.displayMetrics.density * tv.resources.configuration.fontScale)
        if (sp < WIDGET_MIN_SP - 0.05f) return listOf("too small (${"%.1f".format(sp)} sp): \"$text\"")
        val room = tv.width - tv.totalPaddingLeft - tv.totalPaddingRight
        val shown = minOf(layout.lineCount, tv.maxLines)
        val wide = (0 until shown).any { layout.getLineWidth(it) > room + 1.5f }
        return FitCheck.check(text, layout.lineCount, { layout.getLineEnd(it) },
            { it >= tv.maxLines || layout.getEllipsisCount(it) > 0 }, wide || room <= 0)
    }

    /** Each text's box in the widget, in dp. */
    private fun spacing(view: View, size: DpSize): List<String> {
        val d = context.resources.displayMetrics.density
        val boxes = texts(view).filter { it.layout != null && it.width > 0 }.map { tv ->
            var x = 0f; var y = 0f
            var v: View? = tv
            while (v != null && v !== view) { x += v.left - v.scrollX; y += v.top - v.scrollY; v = v.parent as? View }
            // The text itself, not the whole view: a TextView can be wider than its words.
            val layout = tv.layout
            val lines = minOf(layout.lineCount, tv.maxLines)
            val l = (0 until lines).minOf { layout.getLineLeft(it) } + tv.totalPaddingLeft
            val r = (0 until lines).maxOf { layout.getLineRight(it) } + tv.totalPaddingLeft
            val top = tv.totalPaddingTop + layout.getLineTop(0)
            val bottom = tv.totalPaddingTop + layout.getLineBottom(lines - 1)
            app.betterweather.SpacingCheck.Box(layout.text.toString(), (x + l) / d, (y + top) / d, (x + r) / d, (y + bottom) / d)
        }
        return app.betterweather.SpacingCheck.check(boxes, size.width.value, minGap = 2f)
    }

    @Test fun everyWidgetFitsInEveryLanguage() {
        val found = mutableListOf<String>()
        for (lang in Lang.entries) {
            I18n.override = lang
            for ((name, widget, size) in cases) {
                val view = lay(widget, size)
                val where = "${lang.code} · $name (${size.width.value.toInt()}×${size.height.value.toInt()})"
                texts(view).flatMap(::problems).distinct().forEach { found += "$where · $it" }
                spacing(view, size).distinct().forEach { found += "$where · $it" }
            }
        }
        println("WIDGETFIT ${found.size} problems")
        found.forEach { println("WIDGETFIT $it") }
        assertTrue("Widget text that does not fit:\n" + found.joinToString("\n"), found.isEmpty())
    }
}
