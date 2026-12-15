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
        setContent { BetterWeatherTheme { App() } }
    }

    /** Widgets set to "Where I am" get a fresh rough fix while the app is open (at most hourly). */
    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            val before = Places.here(this@MainActivity)
            val after = Locator.update(this@MainActivity)
            if (after != before) WidgetRefresh.updateAll(this@MainActivity)
        }
    }
}

private enum class Tab(val label: String) { TODAY("Today"), COMPARE("Compare"), MAP("Map"), PLACES("Places"), SETTINGS("Settings") }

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

private fun Tab.icon(): ImageVector = when (this) {
    Tab.TODAY -> Icons.Filled.Home
    Tab.COMPARE -> CompareIcon
    Tab.MAP -> MapIcon
    Tab.PLACES -> Icons.Filled.Place
    Tab.SETTINGS -> Icons.Filled.Settings
}

@Composable
private fun App() {
    // Compare and Map are finished; the others follow their own mockups.
    var tab by rememberSaveable { mutableStateOfTab() }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Surface(color = MaterialTheme.colorScheme.surface) {
        if (landscape) {
            Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                    Tab.entries.forEach { t ->
                        NavigationRailItem(selected = tab == t, onClick = { tab = t }, icon = { Icon(t.icon(), null) }, label = { Text(t.label) })
                    }
                }
                Content(tab, landscape = true)
            }
        } else {
            Scaffold(bottomBar = {
                NavigationBar {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(selected = tab == t, onClick = { tab = t }, icon = { Icon(t.icon(), null) }, label = { Text(t.label) })
                    }
                }
            }) { padding -> Box(Modifier.padding(padding)) { Content(tab, landscape = false) } }
        }
    }
}

private fun mutableStateOfTab() = androidx.compose.runtime.mutableStateOf(Tab.COMPARE)

@Composable
private fun Content(tab: Tab, landscape: Boolean) {
    when (tab) {
        Tab.COMPARE -> CompareRoute(landscape)
        Tab.MAP -> app.betterweather.map.MapRoute()
        Tab.PLACES -> app.betterweather.places.PlacesRoute()
        else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("${tab.label} comes in a later step", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
