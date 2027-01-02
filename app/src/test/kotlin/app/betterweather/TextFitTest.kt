package app.betterweather

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.betterweather.compare.CompareBuilder
import app.betterweather.compare.CompareSample
import app.betterweather.compare.CompareScreen
import app.betterweather.compare.DayTable
import app.betterweather.compare.Span
import app.betterweather.core.model.Location
import app.betterweather.map.MapLayer
import app.betterweather.map.MapSample
import app.betterweather.map.MapScreen
import app.betterweather.core.data.places.PlaceResult
import app.betterweather.places.PlaceRow
import app.betterweather.places.PlacesActions
import app.betterweather.places.PlacesScreen
import app.betterweather.places.PlacesUiState
import app.betterweather.settings.I18n
import app.betterweather.settings.Lang
import app.betterweather.settings.NoteSettings
import app.betterweather.settings.SettingsPage
import app.betterweather.settings.SettingsScreen
import app.betterweather.settings.SettingsValues
import app.betterweather.settings.SunStyle
import app.betterweather.today.SunView
import app.betterweather.today.TodayActions
import app.betterweather.today.TodayBuilder
import app.betterweather.today.TodayScreen
import app.betterweather.today.TodayUiState
import app.betterweather.ui.theme.BetterWeatherTheme
import app.betterweather.ui.theme.ThemeChoice
import app.betterweather.update.Release
import app.betterweather.update.UpdateBannerCard
import app.betterweather.widget.WidgetSample
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant
import java.time.LocalDate

/**
 * Lays out every screen in every language the app speaks, on a small phone (360 dp) with slightly larger text
 * (font scale 1.15), and fails if any word is broken in the middle at a line end or any label is cut off.
 * Also saves the tab bar in every language as one picture (build/screenshots/tabbar-all-languages.png).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xhdpi")
class TextFitTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @After fun reset() { I18n.override = null }

    private val munich = Location("Munich", 48.1372, 11.5761, "DE")
    private val lisbon = Location("Lisbon", 38.7251, -9.1498, "PT")
    private val sample = WidgetSample.widget()

    /** Wednesday noon: the next 24 hours hold both a sunset and a sunrise. */
    private val todayNow = WidgetSample.start + 18 * 3600L
    private val today = TodayBuilder.build("Munich", WidgetSample.forecasts(), todayNow, WidgetSample.zone, where = munich)
    private fun todayState() = TodayUiState(munich, loading = false, data = today,
        labels = WidgetSample.forecasts().associate { it.sourceId to it.label }, zone = WidgetSample.zone)

    private fun places() = PlacesUiState(
        favourites = listOf(PlaceRow(munich, sample), PlaceRow(lisbon, sample.copy(place = "Lisbon", tempNow = 14.0, rainStart = null)),
            PlaceRow(Location("Hamburg", 53.5511, 9.9937, "DE"), null)),
        here = PlaceRow(Location("Garching", 48.25, 11.65), sample.copy(place = "Garching", tempNow = 0.4)),
        locationAllowed = true,
    )

    private val settings = SettingsValues(theme = ThemeChoice.DARK_GREY, notes = NoteSettings(statusBar = true, rainSoon = true, morning = true))
    private val release = Release("1.2.0", 42, Instant.parse("2026-12-16T10:00:00Z"), "https://example.invalid/a.apk", 9_000_000)

    private val screens: List<Pair<String, @Composable () -> Unit>> = listOf(
        "tab bar" to { Box(Modifier.fillMaxSize()) { Box(Modifier.align(androidx.compose.ui.Alignment.BottomCenter)) { BottomBar(Tab.SETTINGS) {} } } },
        "side rail" to { SideRail(Tab.TODAY) {} },
        // A usual phone: 411 dp wide, normal text size.
        "tab bar usual phone" to {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) {
                Box(Modifier.fillMaxSize().wrapContentWidth(unbounded = true)) {
                    Box(Modifier.requiredWidth(411.dp).align(androidx.compose.ui.Alignment.BottomCenter)) { BottomBar(Tab.SETTINGS) {} }
                }
            }
        },
        "Today" to { TodayScreen(todayState(), TodayActions(), now = todayNow) { UpdateBannerCard(release, {}, {}) } },
        "Today loading" to { TodayScreen(todayState().copy(loading = true, location = munich.copy(name = "Garmisch-Partenkirchen")), TodayActions(), now = todayNow) },
        // The sun times in each style, open (all six times) and closed.
        "Today sun line open" to { TodayScreen(todayState(), TodayActions(), SunView(SunStyle.LINE, open = true), todayNow) },
        "Today sun bar" to { TodayScreen(todayState(), TodayActions(), SunView(SunStyle.BAR), todayNow) },
        "Today sun bar open" to { TodayScreen(todayState(), TodayActions(), SunView(SunStyle.BAR, open = true), todayNow) },
        "Today sun arc open" to { TodayScreen(todayState(), TodayActions(), SunView(SunStyle.ARC, open = true), todayNow) },
        "Today sun cards" to { TodayScreen(todayState(), TodayActions(), SunView(SunStyle.TILES), todayNow) },
        "Today sun cards open" to { TodayScreen(todayState(), TodayActions(), SunView(SunStyle.TILES, open = true), todayNow) },
        "Compare 48 h" to { CompareScreen(CompareSample.state(Span.HOURS_48), false, onRefresh = {}, onSpan = {}, onSelect = {}) },
        "Compare 48 h inches" to { CompareScreen(CompareSample.state(Span.HOURS_48), false, onRefresh = {}, onSpan = {}, onSelect = {}) },
        "Compare 10 days" to { CompareScreen(CompareSample.state(Span.DAYS_10), false, onRefresh = {}, onSpan = {}, onSelect = {}) },
        "Compare day" to {
            val d = LocalDate.of(2026, 12, 17)
            CompareScreen(CompareSample.state(Span.DAY).copy(location = lisbon, day = d, dayData = CompareBuilder.day(CompareSample.sample(), CompareSample.zone, d),
                fromPlaces = true), false, onRefresh = {}, onSpan = {}, onSelect = {})
        },
        "Compare day table" to { DayTable(CompareSample.state(Span.HOURS_48, openDay = LocalDate.of(2026, 12, 17)), onOpenDay = {}, onSelect = {}, modifier = Modifier.padding(16.dp)) },
        "Map rain" to { MapScreen(MapSample.state(MapLayer.RAIN), onLayer = {}, onSeek = {}, onPlay = {}, onRetry = {}) { Box(Modifier.fillMaxSize()) } },
        "Map other zone" to { MapScreen(MapSample.state(MapLayer.RAIN).copy(zone = java.time.ZoneId.of("America/New_York")), onLayer = {}, onSeek = {}, onPlay = {}, onRetry = {}) { Box(Modifier.fillMaxSize()) } },
        "Map other zone forecast" to { MapScreen(MapSample.state(MapLayer.RAIN, MapSample.now + 6 * 3600).copy(zone = java.time.ZoneId.of("America/New_York")), onLayer = {}, onSeek = {}, onPlay = {}, onRetry = {}) { Box(Modifier.fillMaxSize()) } },
        "Map wind" to { MapScreen(MapSample.state(MapLayer.WIND), onLayer = {}, onSeek = {}, onPlay = {}, onRetry = {}) { Box(Modifier.fillMaxSize()) } },
        "Places" to { PlacesScreen(places(), PlacesActions()) },
        "Places open row" to { PlacesScreen(places(), PlacesActions(), munich.cacheKey) },
        "Places edit" to { PlacesScreen(places().copy(editing = true), PlacesActions()) },
        "Places allow" to { PlacesScreen(places().copy(locationAllowed = false, here = null), PlacesActions()) },
        "Places location off" to { PlacesScreen(places().copy(here = null, hereProblem = app.betterweather.places.HereProblem.OFF), PlacesActions()) },
        "Places no position" to { PlacesScreen(places().copy(here = null, hereProblem = app.betterweather.places.HereProblem.NOT_FOUND), PlacesActions()) },
        "Places search" to { PlacesScreen(places().copy(query = "Lisb", results = listOf(PlaceResult(lisbon, "Lisbon District, Portugal"))), PlacesActions()) },
        "Settings" to { SettingsScreen(settings, SettingsPage.MAIN, onPage = {}, onChange = {}, version = "1.2.0") },
        // The sun style choice (shown in a dialog about 280 dp wide).
        "Settings sun style" to { Box(Modifier.padding(horizontal = 40.dp, vertical = 24.dp)) {
            app.betterweather.settings.SunStyleList(SunStyle.LINE, app.betterweather.today.SunDay.of(munich.latitude, munich.longitude, WidgetSample.zone, todayNow)) {}
        } },
        "Settings notifications" to { SettingsScreen(settings, SettingsPage.NOTIFICATIONS, onPage = {}, onChange = {}, version = "1.2.0") },
        "Settings sources" to { SettingsScreen(settings, SettingsPage.SOURCES, onPage = {}, onChange = {}, version = "1.2.0") },
        "Settings sources measured" to { SettingsScreen(settings, SettingsPage.SOURCES, onPage = {}, onChange = {}, version = "1.2.0",
            accuracy = app.betterweather.settings.SettingsSamples.accuracy) },
        "Settings about" to { SettingsScreen(settings, SettingsPage.ABOUT, onPage = {}, onChange = {}, version = "1.2.0") },
    )

    /** Every text on screen as a box in dp, noting whether it sits in something that scrolls sideways. */
    private fun spacing(): List<String> {
        val d = rule.activity.resources.displayMetrics.density
        val nodes = rule.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Text), useUnmergedTree = true)
            .fetchSemanticsNodes()
        val boxes = nodes.map { n ->
            var p = n.parent
            var scrolls = false
            while (p != null) {
                if (p.config.contains(androidx.compose.ui.semantics.SemanticsProperties.HorizontalScrollAxisRange)) scrolls = true
                p = p.parent
            }
            val b = n.boundsInRoot
            val text = n.config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString("") { it.text }
            // The words themselves, not the whole text box: a text that fills a row is wider than its words.
            val r = mutableListOf<TextLayoutResult>().also { out -> (if (n.config.contains(SemanticsActions.GetTextLayoutResult)) n.config[SemanticsActions.GetTextLayoutResult].action else null)?.invoke(out) }.firstOrNull()
            // Right-to-left lines are placed within the paragraph's full width, not the text's box: use the box for them.
            val rtl = r != null && r.lineCount > 0 && r.multiParagraph.getParagraphDirection(0) == androidx.compose.ui.text.style.ResolvedTextDirection.Rtl
            if (r == null || r.lineCount == 0 || rtl) SpacingCheck.Box(text, b.left / d, b.top / d, b.right / d, b.bottom / d, scrolls)
            else {
                val l = (0 until r.lineCount).minOf { r.getLineLeft(it) }
                val rt = (0 until r.lineCount).maxOf { r.getLineRight(it) }
                SpacingCheck.Box(text, (b.left + l) / d, b.top / d, (b.left + rt) / d, b.bottom / d, scrolls)
            }
        }
        // Only what is on screen: lists may lay out rows below the visible part.
        return SpacingCheck.check(boxes.filter { it.top < 780f && it.bottom > 0f }, 360f, minGap = 4f)
    }

    private fun layouts(): List<TextLayoutResult> =
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes().mapNotNull { n ->
            val out = mutableListOf<TextLayoutResult>()
            n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(out)
            out.firstOrNull()
        }

    private fun problems(r: TextLayoutResult): List<String> {
        val text = r.layoutInput.text.text
        // A line wider than the text's own box is drawn past its edge (or clipped).
        // Two ways to measure a line: its edges (which skip the space a wrapped line ends in) and the paragraph's own
        // width (which right-to-left lines with digits need). A line only overflows when both say so.
        val over = (0 until r.lineCount).maxOfOrNull {
            minOf(r.getLineRight(it) - r.getLineLeft(it), r.multiParagraph.getLineWidth(it)) - r.size.width
        } ?: 0f
        // Lines hidden below maxLines without "…" are cut off too.
        return FitCheck.check(text, r.lineCount, { r.getLineEnd(it) }, { r.isLineEllipsized(it) || r.didOverflowHeight }, over > 1f)
            .map { if (it.startsWith("does not fit")) "$it (${over.toInt()} px over ${r.size.width} px)" else it }
    }

    @Test fun everyScreenFitsInEveryLanguage() {
        val step = mutableIntStateOf(0)
        val screen = mutableStateOf<@Composable () -> Unit>({})
        rule.setContent {
            key(step.intValue) {
                val rtl = I18n.now.rtl
                CompositionLocalProvider(
                    LocalDensity provides Density(LocalDensity.current.density, 1.15f),
                    LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                ) {
                    BetterWeatherTheme(ThemeChoice.DARK_GREY) {
                        Surface(color = MaterialTheme.colorScheme.surface) { Box(Modifier.size(360.dp, 780.dp)) { screen.value() } }
                    }
                }
            }
        }
        val found = mutableListOf<String>()
        val bars = mutableListOf<Bitmap>()
        for (lang in Lang.entries) {
            I18n.override = lang
            for ((name, content) in screens) {
                app.betterweather.settings.AppSettings.setForTest(SettingsValues(rain = if (name.endsWith("inches"))
                    app.betterweather.core.model.PrecipitationUnit.INCHES else app.betterweather.core.model.PrecipitationUnit.MILLIMETRES))
                screen.value = content
                step.intValue++
                rule.waitForIdle()
                val all = layouts()
                if (name != "tab bar usual phone") spacing().distinct().forEach { found += "${lang.code} · $name · $it" }
                all.flatMap(::problems).distinct().forEach { found += "${lang.code} · $name · $it" }
                // Readable: nothing shrinks below the app's smallest size.
                val floor = when (name) { "tab bar", "side rail" -> TAB_MIN.value; "tab bar usual phone" -> 11f; else -> app.betterweather.ui.MIN_TEXT.value }
                all.filter { it.layoutInput.style.fontSize.value < floor - 0.01f }.forEach {
                    found += "${lang.code} · $name · too small (${it.layoutInput.style.fontSize}): \"${it.layoutInput.text.text}\""
                }
                // Even: the five tab labels share one size.
                if (name.startsWith("tab bar") || name == "side rail") {
                    val sizes = all.map { it.layoutInput.style.fontSize.value }.distinct()
                    println("TABSIZE ${lang.code} $name $sizes")
                    if (sizes.size > 1) found += "${lang.code} · $name · labels in different sizes: $sizes"
                }
                if (name == "tab bar") bars += tabBar()
                if (lang == Lang.DE && (name.startsWith("Today") || name in setOf("Compare 48 h", "Compare 48 h inches", "Compare day table", "Settings", "Settings sun style"))) save("fit-de-" + name.replace(' ', '-').lowercase())
            }
        }
        saveBars(bars)
        println("TEXTFIT ${found.size} problems")
        found.forEach { println("TEXTFIT $it") }
        assertTrue("Text that does not fit:\n" + found.joinToString("\n"), found.isEmpty())
    }

    private fun save(name: String) {
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        File(File("build/screenshots").apply { mkdirs() }, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The bottom 100 dp of the window: the tab bar. */
    private fun tabBar(): Bitmap {
        val view = rule.activity.window.decorView
        val all = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(all))
        val d = view.resources.displayMetrics.density
        val h = (96 * d).toInt()
        val bottom = (780 * d).toInt().coerceAtMost(all.height)
        return Bitmap.createBitmap(all, 0, bottom - h, (360 * d).toInt().coerceAtMost(all.width), h)
    }

    private fun saveBars(bars: List<Bitmap>) {
        if (bars.isEmpty()) return
        val w = bars.maxOf { it.width }
        val out = Bitmap.createBitmap(w, bars.sumOf { it.height }, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        var y = 0f
        bars.forEach { c.drawBitmap(it, 0f, y, null); y += it.height }
        File(File("build/screenshots").apply { mkdirs() }, "tabbar-all-languages.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
