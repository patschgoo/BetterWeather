package app.betterweather.places

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.betterweather.core.data.places.PlaceResult
import app.betterweather.core.model.Location
import app.betterweather.ui.theme.BetterWeatherTheme
import app.betterweather.ui.theme.ThemeChoice
import app.betterweather.widget.WidgetSample
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders the Places tab: the list, search results, Edit mode and the location card. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class PlacesScreenRenderTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val sample = WidgetSample.widget()
    private val munich = Location("Munich", 48.1372, 11.5761, "DE")
    private val lisbon = Location("Lisbon", 38.7251, -9.1498, "PT")
    private val hamburg = Location("Hamburg", 53.5511, 9.9937, "DE")
    private val garching = Location("Garching", 48.25, 11.65)

    private val list = PlacesUiState(
        favourites = listOf(
            PlaceRow(munich, sample),
            PlaceRow(lisbon, sample.copy(place = "Lisbon", tempNow = 14.0, rainStart = null)),
            PlaceRow(hamburg, null),
        ),
        here = PlaceRow(garching, sample.copy(place = "Garching", tempNow = 0.4)),
        locationAllowed = true,
    )

    private fun render(name: String, state: PlacesUiState, actions: PlacesActions = PlacesActions(), open: String? = null) {
        rule.setContent {
            BetterWeatherTheme(ThemeChoice.DARK_GREY) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.size(390.dp, 844.dp)) { PlacesScreen(state, actions, open) }
                }
            }
        }
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        File(File("build/screenshots").apply { mkdirs() }, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun list() {
        render("places-list", list)
        rule.onNodeWithText("Garching").assertExists()
        rule.onNodeWithText("Rain from 02:00 · ${sample.agreeNow}/${sample.sourceCount} agree", useUnmergedTree = true)
    }

    @Test fun askForLocation() {
        var allowed = false
        render("places-allow-card", list.copy(locationAllowed = false, here = null), PlacesActions(onAllow = { allowed = true }))
        rule.onNodeWithText("Allow").performClick()
        assertEquals(true, allowed)
    }

    @Test fun locationOffOffersTheSwitch() {
        var tapped = false
        render("places-location-off", list.copy(here = null, hereProblem = HereProblem.OFF), PlacesActions(onTurnOn = { tapped = true }))
        rule.onNodeWithText("Location is off on the phone").assertExists()
        rule.onNodeWithText("Turn on").performClick()
        assertEquals(true, tapped)
    }

    @Test fun noPositionOffersRetry() {
        var tapped = false
        render("places-no-position", list.copy(here = null, hereProblem = HereProblem.NOT_FOUND), PlacesActions(onFind = { tapped = true }))
        rule.onNodeWithText("No position found").assertExists()
        rule.onNodeWithText("Retry").performClick()
        assertEquals(true, tapped)
    }

    @Test fun search() {
        val results = listOf(
            PlaceResult(lisbon, "Lisbon District, Portugal"),
            PlaceResult(Location("Lisbon", 40.772, -80.768, "US"), "Ohio, United States"),
            PlaceResult(Location("Lisburn", 54.523, -6.035, "GB"), "Northern Ireland, United Kingdom"),
        )
        var added: PlaceResult? = null
        render("places-search", list.copy(query = "Lisb", results = results), PlacesActions(onAdd = { added = it }))
        rule.onNodeWithText("Saved").assertExists()
        rule.onNodeWithContentDescription("Save Lisburn").performClick()
        assertEquals("Lisburn", added?.location?.name)
    }

    @Test fun editMode() {
        var yours: Location? = null
        render("places-edit", list.copy(editing = true), PlacesActions(onMakeYourPlace = { yours = it }))
        rule.onNodeWithContentDescription("Make Hamburg your place").performClick()
        assertEquals(hamburg, yours)
    }

    @Test fun openRowTapsADayAndTheMap() {
        var day: Pair<Location, java.time.LocalDate>? = null
        var map: Location? = null
        render("places-open-row", list, PlacesActions(onOpenDay = { l, d -> day = l to d }, onOpenMap = { map = it }), open = munich.cacheKey)
        rule.onNodeWithText("Tap a day for Compare").assertExists()
        rule.onNodeWithText("Map ›").performClick()
        assertEquals(munich, map)
        val first = sample.days.first().date
        rule.onNodeWithText(first.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())).performClick()
        assertEquals(munich to first, day)
        rule.onNodeWithText("Munich").performClick() // closes the row
        rule.onNodeWithText("Tap a day for Compare").assertDoesNotExist()
    }
}
