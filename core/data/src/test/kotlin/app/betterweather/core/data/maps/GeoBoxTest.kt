package app.betterweather.core.data.maps

import app.betterweather.core.data.net.HttpClientFactory
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The map fetches weather for what is on screen, not only around the place it opened on. */
class GeoBoxTest {
    private val munich = GeoBox.around(48.14, 11.58, 1.5, 2.2)
    private val alpsAndGermany = GeoBox(55.0, 44.0, 4.0, 18.0)

    @Test fun containsClipsAndGrows() {
        assertTrue(alpsAndGermany.contains(munich))
        assertFalse(munich.contains(alpsAndGermany))
        val clip = GeoBox(60.0, 50.0, 0.0, 10.0).clip(RadarClient.AREA)!!
        assertEquals(GeoBox(55.8, 50.0, 4.5, 10.0), clip)
        assertNull(GeoBox(40.0, 36.0, -10.0, -6.0).clip(RadarClient.AREA))
        val g = munich.grown(0.5)
        assertEquals(munich.latSpan * 2, g.latSpan, 1e-9)
        assertTrue(GeoBox(79.0, 70.0, 170.0, 179.0).grown(1.0).let { it.north <= GeoBox.MAX_LAT && it.east <= 180.0 })
    }

    @Test fun gridSpansTheWholeBoxWithRoughlySquareCells() {
        val client = ForecastGridClient(HttpClientFactory.create())
        // A tall phone screen zoomed out over central Europe.
        val (lats, lons) = client.gridFor(alpsAndGermany)
        assertEquals(alpsAndGermany.north, lats.first(), 1e-9)
        assertEquals(alpsAndGermany.south, lats.last(), 1e-9)
        assertEquals(alpsAndGermany.west, lons.first(), 1e-9)
        assertEquals(alpsAndGermany.east, lons.last(), 1e-9)
        assertTrue(lats.size * lons.size <= ForecastGridClient.ROWS * ForecastGridClient.COLS)
        val tall = client.gridFor(GeoBox(56.0, 40.0, 8.0, 14.0)).let { it.first.size to it.second.size }
        assertTrue("rows ${tall.first} cols ${tall.second}", tall.first > tall.second)
    }

    @Test fun radarAskedForTheVisiblePartOfGermanyAndShrunk() = runTest {
        val body = javaClass.getResource("/fixtures/brightsky-radar-munich.json")!!.readText()
        val server = MockWebServer().apply { start() }
        try {
            server.enqueue(MockResponse.Builder().code(200).body(body).build())
            val client = RadarClient(HttpClientFactory.create(), server.url("/").toString().trimEnd('/'))
            assertTrue(client.covers(alpsAndGermany))
            assertFalse(client.covers(GeoBox(40.0, 36.0, -10.0, -6.0)))
            client.fetch(alpsAndGermany)
            val url = server.takeRequest().url.toString()
            // The radar area clipped to the screen: centre and a radius out to its corners, at most all of Germany.
            val distance = Regex("distance=(\\d+)").find(url)!!.groupValues[1].toInt()
            assertTrue("$distance", distance in 500_000..RadarClient.MAX_DISTANCE)
            assertTrue(url, url.contains("lat=50.75") && url.contains("lon=10.25"))
            // A big picture is shrunk, keeping the heaviest rain of each block.
            val full = client.parse(body)!!
            val small = client.parse(body, maxSide = 100)!!
            assertEquals(76, small.frames[0].width)
            assertEquals(full.frames[0].values.max(), small.frames[0].values.max())
        } finally { server.close() }
    }
}
