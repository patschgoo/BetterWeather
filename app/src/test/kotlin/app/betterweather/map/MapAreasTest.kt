package app.betterweather.map

import app.betterweather.core.data.maps.GeoBox
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapAreasTest {
    private val fetched = GeoBox(50.0, 46.0, 8.0, 16.0)

    @Test fun smallPansNeedNothing() {
        assertFalse(MapAreas.stale(fetched, GeoBox(49.0, 47.0, 9.5, 12.5)))
    }

    @Test fun zoomingOutOrPanningPastTheEdgeFetchesAgain() {
        assertTrue(MapAreas.stale(null, fetched))
        assertTrue(MapAreas.stale(fetched, GeoBox(54.0, 44.0, 4.0, 18.0)))
        assertTrue(MapAreas.stale(fetched, GeoBox(51.0, 49.0, 10.0, 13.0)))
    }

    @Test fun zoomingFarInFetchesFinerDetail() {
        assertTrue(MapAreas.stale(fetched, GeoBox(48.3, 48.0, 11.4, 11.8)))
    }
}
