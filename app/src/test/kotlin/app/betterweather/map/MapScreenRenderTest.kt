package app.betterweather.map

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.betterweather.ui.theme.BetterWeatherTheme
import app.betterweather.ui.theme.ThemeChoice
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders the Map tab with a stand-in for MapLibre (its native code doesn't run off-device):
 * a plain backdrop with the overlay picture and marks, so the colours, chips and slider can be checked.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class MapScreenRenderTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Composable
    private fun FakeMap(overlay: MapOverlay?, dark: Boolean) {
        BoxWithConstraints(Modifier.fillMaxSize().background(if (dark) Color(0xFF1C2026) else Color(0xFFE9ECEF))) {
            if (overlay == null) return@BoxWithConstraints
            Image(overlay.bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            val q = overlay.quad
            overlay.marks.forEach { m ->
                val x = maxWidth * ((m.at.lon - q.northWest.lon) / (q.northEast.lon - q.northWest.lon)).toFloat()
                val y = maxHeight * ((q.northWest.lat - m.at.lat) / (q.northWest.lat - q.southWest.lat)).toFloat()
                Box(Modifier.offset(x - 12.dp, y - 12.dp)) {
                    m.arrowDeg?.let { Text("↑", color = Color.White, modifier = Modifier.rotate(it.toFloat())) }
                    m.label?.let { Text(it, color = Color.White, modifier = Modifier.offset(0.dp, if (m.arrowDeg != null) 18.dp else 0.dp)) }
                }
            }
        }
    }

    private fun render(name: String, theme: ThemeChoice, state: MapUiState, onLayer: (MapLayer) -> Unit = {}) {
        rule.setContent {
            BetterWeatherTheme(theme) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.size(390.dp, 844.dp)) {
                        MapScreen(state, onLayer = onLayer, onSeek = {}, onPlay = {}, onRetry = {}) { FakeMap(it, theme != ThemeChoice.LIGHT) }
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

    @Test fun radarNow() = render("map-rain-radar-now", ThemeChoice.DARK_GREY, MapSample.state(MapLayer.RAIN))
    @Test fun rainForecast() = render("map-rain-forecast-6h", ThemeChoice.DARK_GREY, MapSample.state(MapLayer.RAIN, MapSample.now + 6 * 3600))
    @Test fun temperature() = render("map-temperature", ThemeChoice.DARK_GREY, MapSample.state(MapLayer.TEMPERATURE))
    @Test fun wind() = render("map-wind", ThemeChoice.NAVY, MapSample.state(MapLayer.WIND))
    @Test fun rainLight() = render("map-rain-light", ThemeChoice.LIGHT, MapSample.state(MapLayer.RAIN, MapSample.now + 1500))
    @Test fun loadingAndError() = render("map-error", ThemeChoice.DARK_GREY,
        MapUiState(MapSample.munich, MapSample.zone, loading = false, error = "Map data could not be loaded. Check the connection and try again."))

    /** Another time zone: the place's time, marked, with the phone's beside it. */
    @Test fun otherTimeZone() {
        val s = MapSample.state(MapLayer.RAIN, MapSample.now + 6 * 3600).copy(zone = java.time.ZoneId.of("America/New_York"))
        render("map-other-zone", ThemeChoice.NAVY, s)
        rule.onNodeWithText("Local time").assertExists()
        val step = s.step!!
        // 22:00 on Tuesday in New York is Wednesday in Munich.
        assert(subtitles(s, step).last().startsWith("Your time Wed")) { subtitles(s, step) }
        // The same clock under another name is not another time.
        assertEquals(1, subtitles(s.copy(zone = java.time.ZoneId.of("Europe/Vienna")), step).size)
    }

    /** New data for the same hour (after a pan or zoom) must give a new key, or the map keeps the old picture. */
    @Test fun newDataForTheSameHourRedrawsTheMap() {
        val s = MapSample.state(MapLayer.RAIN, MapSample.now + 6 * 3600)
        val before = MapArt.overlay(s)!!
        val after = MapArt.overlay(s.copy(grid = MapSample.grid()))!!
        assert(before.key != after.key)
        val radarBefore = MapArt.overlay(MapSample.state(MapLayer.RAIN))!!
        val radarAfter = MapArt.overlay(MapSample.state(MapLayer.RAIN).copy(radar = MapSample.radar()))!!
        assert(radarBefore.key != radarAfter.key)
        // Dark mode draws rain in its brighter colours.
        assert(MapArt.overlay(s, dark = true)!!.key != before.key)
    }

    @Test fun chipsSwitchLayers() {
        var picked: MapLayer? = null
        render("map-chips", ThemeChoice.DARK_GREY, MapSample.state(MapLayer.RAIN)) { picked = it }
        rule.onNodeWithText("Wind").performClick()
        assertEquals(MapLayer.WIND, picked)
    }
}
