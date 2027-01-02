package app.betterweather

import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.betterweather.compare.CompareRoute
import app.betterweather.ui.theme.BetterWeatherTheme
import androidx.lifecycle.lifecycleScope
import app.betterweather.places.Locator
import app.betterweather.places.Places
import app.betterweather.widget.WidgetRefresh
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        takeDay(intent)
        setContent {
            val settings by app.betterweather.settings.AppSettings.state.collectAsState()
            // Right-to-left for Arabic, Hebrew and Persian, left-to-right when English is picked on such a phone.
            val direction = if (app.betterweather.settings.I18n.lang.rtl) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides direction) {
                BetterWeatherTheme(settings.theme) {
                    App()
                    app.betterweather.update.UpdateSheet()
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        takeDay(intent)
    }

    /** A tap on a forecast-change note: Compare opens on that day. */
    private fun takeDay(intent: android.content.Intent?) {
        if (intent?.action != OPEN_DAY) return
        openDay.value = intent.getStringExtra(EXTRA_DATE)?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: java.time.LocalDate.now()
        intent.action = null
    }

    companion object {
        const val OPEN_DAY = "app.betterweather.OPEN_DAY"
        const val EXTRA_DATE = "date"
        /** The day a notification asked to open, until the app has opened it. */
        val openDay = kotlinx.coroutines.flow.MutableStateFlow<java.time.LocalDate?>(null)
    }

    /** Widgets set to "Where I am" get a fresh rough fix while the app is open (at most hourly). */
    override fun onResume() {
        super.onResume()
        AppResumed.tick()
        if (app.betterweather.notes.Notes.anyOn()) app.betterweather.notes.Notes.sync(this)
        runCatching { WidgetRefresh.reschedule(this) }
        lifecycleScope.launch { app.betterweather.update.Updater.checkDaily(this@MainActivity) }
        lifecycleScope.launch {
            val before = Places.here(this@MainActivity)
            val after = Locator.update(this@MainActivity)
            if (after != before) WidgetRefresh.updateAll(this@MainActivity)
        }
    }
}

internal enum class Tab(val label: String) { TODAY("Today"), COMPARE("Compare"), MAP("Map"), PLACES("Places"), SETTINGS("Settings") }

private val CompareIcon: ImageVector = ImageVector.Builder("Compare", 24.dp, 24.dp, 24f, 24f).apply {
    path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
        moveTo(3f, 17f); lineTo(8f, 11f); lineTo(12f, 15f); lineTo(20f, 6f)
        moveTo(3f, 21f); lineTo(21f, 21f)
    }
}.build()

private val MapIcon: ImageVector = ImageVector.Builder("Map", 24.dp, 24.dp, 24f, 24f).apply {
    path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
        moveTo(9f, 4f); lineTo(3f, 6f); lineTo(3f, 20f); lineTo(9f, 18f); lineTo(15f, 20f); lineTo(21f, 18f); lineTo(21f, 4f); lineTo(15f, 6f); close()
        moveTo(9f, 4f); lineTo(9f, 18f); moveTo(15f, 6f); lineTo(15f, 20f)
    }
}.build()

internal fun Tab.icon(): ImageVector = when (this) {
    Tab.TODAY -> Icons.Filled.Home
    Tab.COMPARE -> CompareIcon
    Tab.MAP -> MapIcon
    Tab.PLACES -> Icons.Filled.Place
    Tab.SETTINGS -> Icons.Filled.Settings
}

@Composable
private fun App() {
    var tab by rememberSaveable { mutableStateOfTab() }
    // Shared with Places, which opens Compare for a day or the Map for a place.
    val compare: app.betterweather.compare.CompareViewModel = androidx.hilt.navigation.compose.hiltViewModel()
    val map: app.betterweather.map.MapViewModel = androidx.hilt.navigation.compose.hiltViewModel()
    val pick = { t: Tab ->
        // The tab bar always opens your place.
        if (t == Tab.COMPARE) compare.showHome()
        if (t == Tab.MAP) map.showHome()
        tab = t
    }
    // Where Compare's back arrow returns to: the tab that opened a day.
    var backTab by rememberSaveable { androidx.compose.runtime.mutableStateOf(Tab.PLACES) }
    val links = Links(
        openDay = { place, day -> backTab = tab; compare.showDay(place, day); tab = Tab.COMPARE },
        openMap = { place -> map.showPlace(place); tab = Tab.MAP },
        back = { compare.showHome(); tab = backTab },
        openFlag = { day -> compare.showHome(); compare.setSpan(app.betterweather.compare.Span.DAYS_10); compare.openDay(day); tab = Tab.COMPARE },
        places = { tab = Tab.PLACES },
    )
    // Before the screens, so their own Back (a Settings page, Compare for a day) goes first.
    BackToToday(tab) { tab = Tab.TODAY }
    // A tap on a change notification (or on the change line on Today): Compare on that day.
    val context = androidx.compose.ui.platform.LocalContext.current
    val asked by MainActivity.openDay.collectAsState()
    androidx.compose.runtime.LaunchedEffect(asked) {
        asked?.let { links.openDay(Places.home(context), it); MainActivity.openDay.value = null }
    }
    // Screens read units and the clock while drawing: redraw them when those change.
    val s by app.betterweather.settings.AppSettings.state.collectAsState()
    val unitsKey = listOf(s.temperature, s.wind, s.rain, s.clock24)
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Surface(color = MaterialTheme.colorScheme.surface) {
        if (landscape) {
            Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                SideRail(tab, pick)
                androidx.compose.runtime.key(unitsKey) { Content(tab, landscape = true, compare, map, links) }
            }
        } else {
            Scaffold(bottomBar = { BottomBar(tab, pick) }) { padding -> Box(Modifier.padding(padding)) { androidx.compose.runtime.key(unitsKey) { Content(tab, landscape = false, compare, map, links) } } }
        }
    }
}

/**
 * The tab bar. Labels stay on one line in every language and share one size: when a long word ("Einstellungen")
 * needs a smaller size, all five labels use it, so they never look mismatched.
 */
@Composable
internal fun BottomBar(tab: Tab, pick: (Tab) -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints {
        val labels = Tab.entries.map { app.betterweather.settings.t(it.label) }
        val style = MaterialTheme.typography.labelMedium
        // Below 11 sp only on a small phone with large text; on a usual phone the labels stay at 11 sp or more.
        val size = app.betterweather.ui.rememberFitSize(labels, style, maxWidth / Tab.entries.size - 8.dp, minSize = TAB_MIN)
        NavigationBar {
            Tab.entries.forEachIndexed { i, t ->
                NavigationBarItem(selected = tab == t, onClick = { pick(t) }, icon = { Icon(t.icon(), null) },
                    label = { app.betterweather.ui.FitText(labels[i], style = style.copy(fontSize = size), minSize = size) })
            }
        }
    }
}

/** The smallest tab label, reached only with large text on a small phone: 8.5 sp at text size 115 % reads like 10 sp. */
internal val TAB_MIN = 8.5.sp

/** The tab bar on the side, in landscape; labels share one size the same way. */
@Composable
internal fun SideRail(tab: Tab, pick: (Tab) -> Unit) {
    val labels = Tab.entries.map { app.betterweather.settings.t(it.label) }
    val style = MaterialTheme.typography.labelMedium
    val size = app.betterweather.ui.rememberFitSize(labels, style, 72.dp, minSize = TAB_MIN)
    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
        Tab.entries.forEachIndexed { i, t ->
            NavigationRailItem(selected = tab == t, onClick = { pick(t) }, icon = { Icon(t.icon(), null) },
                label = { app.betterweather.ui.FitText(labels[i], Modifier.padding(horizontal = 4.dp), style = style.copy(fontSize = size), minSize = size) })
        }
    }
}

/** Back on any other tab returns to Today; on Today it leaves the app. */
@Composable
internal fun BackToToday(tab: Tab, toToday: () -> Unit) {
    androidx.activity.compose.BackHandler(enabled = tab != Tab.TODAY) { toToday() }
}

private class Links(
    val openDay: (app.betterweather.core.model.Location, java.time.LocalDate) -> Unit,
    val openMap: (app.betterweather.core.model.Location) -> Unit,
    val back: () -> Unit,
    val openFlag: (java.time.LocalDate) -> Unit,
    val places: () -> Unit,
)

private fun mutableStateOfTab() = androidx.compose.runtime.mutableStateOf(Tab.TODAY)

@Composable
private fun Content(tab: Tab, landscape: Boolean, compare: app.betterweather.compare.CompareViewModel, map: app.betterweather.map.MapViewModel, links: Links) {
    when (tab) {
        Tab.TODAY -> app.betterweather.today.TodayRoute(app.betterweather.today.TodayActions(
            onPlaces = links.places, onDay = links.openDay, onFlag = links.openFlag))
        Tab.COMPARE -> CompareRoute(landscape, compare, onBack = links.back)
        Tab.MAP -> app.betterweather.map.MapRoute(map)
        Tab.PLACES -> app.betterweather.places.PlacesRoute(onOpenDay = links.openDay, onOpenMap = links.openMap)
        Tab.SETTINGS -> app.betterweather.settings.SettingsRoute()
    }
}
