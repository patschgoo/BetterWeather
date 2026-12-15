package app.betterweather.places

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.betterweather.compare.CompareViewModel
import app.betterweather.core.model.Location
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlacesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val lisbon = Location("Lisbon", 38.72, -9.14, "PT")
    private val garching = Location("Garching", 48.25, 11.65)

    @Before fun clear() { context.getSharedPreferences("places", Context.MODE_PRIVATE).edit().clear().commit() }

    @Test fun startsWithTheDefaultPlaceAndNoFix() {
        assertEquals(listOf(CompareViewModel.DEFAULT_LOCATION), Places.favourites(context))
        assertNull(Places.here(context))
    }

    @Test fun keepsFavouritesAndTheFix() {
        Places.setFavourites(context, listOf(CompareViewModel.DEFAULT_LOCATION, lisbon))
        Places.setHere(context, Places.Here(garching, 1234L))
        assertEquals(listOf(CompareViewModel.DEFAULT_LOCATION, lisbon), Places.favourites(context))
        assertEquals(Places.Here(garching, 1234L), Places.here(context))
    }

    @Test fun whereIAmFallsBackToTheSetPlaceUntilThereIsAFix() {
        val before = WidgetPlace.WhereIAm.resolve(context)
        assertEquals(CompareViewModel.DEFAULT_LOCATION, before.location)
        assertFalse(before.followsYou)
        Places.setHere(context, Places.Here(garching, 1L))
        val after = WidgetPlace.WhereIAm.resolve(context)
        assertEquals(garching, after.location)
        assertTrue(after.followsYou)
    }

    @Test fun unknownKeysFallBackToTheSetPlace() {
        Places.setFavourites(context, listOf(CompareViewModel.DEFAULT_LOCATION, lisbon))
        assertEquals(WidgetPlace.Favourite(lisbon), WidgetPlace.of(context, Places.key(lisbon)))
        assertEquals(WidgetPlace.Favourite(CompareViewModel.DEFAULT_LOCATION), WidgetPlace.of(context, "fav:0,0"))
        assertEquals(WidgetPlace.Favourite(CompareViewModel.DEFAULT_LOCATION), WidgetPlace.of(context, null))
        assertEquals(WidgetPlace.WhereIAm, WidgetPlace.of(context, "gps"))
    }

    @Test fun severalPlacesDefaultToWhereIAmThenTheSetPlace() {
        assertEquals(listOf(WidgetPlace.WhereIAm, WidgetPlace.Favourite(CompareViewModel.DEFAULT_LOCATION)), WidgetPlace.list(context, null))
        Places.setFavourites(context, listOf(CompareViewModel.DEFAULT_LOCATION, lisbon))
        assertEquals(listOf(WidgetPlace.Favourite(lisbon)), WidgetPlace.list(context, Places.key(lisbon)))
    }
}
