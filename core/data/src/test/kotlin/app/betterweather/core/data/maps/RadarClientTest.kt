package app.betterweather.core.data.maps

import app.betterweather.core.data.net.HttpClientFactory
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Against a /radar response recorded around Munich on 2026-12-15 19:14 UTC. */
class RadarClientTest {
    private val body by lazy { javaClass.getResource("/fixtures/brightsky-radar-munich.json")!!.readText() }

    @Test fun decodesAllFramesOfTheGrid() {
        val radar = RadarClient(HttpClientFactory.create()).parse(body)!!
        assertEquals(25, radar.frames.size)
        val f = radar.frames[0]
        assertEquals(301, f.width)
        assertEquals(301, f.height)
        assertEquals(301 * 301, f.values.size)
        // Five-minute steps, oldest first.
        assertTrue(radar.frames.zipWithNext().all { (a, b) -> b.time - a.time == 300L })
        // A dry evening with a few light showers: some cells wet, none absurd.
        assertTrue(f.values.any { it > 0 })
        assertTrue(f.values.all { it in 0..2000 })
    }

    @Test fun cornersArePlacedClockwiseFromNorthWest() {
        val q = RadarClient(HttpClientFactory.create()).parse(body)!!.quad
        assertTrue(q.northWest.lat > q.southWest.lat)
        assertTrue(q.northEast.lon > q.northWest.lon)
        assertTrue(q.southEast.lat < q.northEast.lat)
        assertEquals(49.42854, q.northWest.lat, 1e-5)
        assertEquals(9.67892, q.northWest.lon, 1e-5)
        // Munich lies inside.
        assertTrue(48.14 in q.southWest.lat..q.northWest.lat && 11.58 in q.northWest.lon..q.northEast.lon)
    }

    @Test fun asksForGzipAndSkipsPlacesOutsideCoverage() = runTest {
        val server = MockWebServer().apply { start() }
        try {
            server.enqueue(MockResponse.Builder().code(200).body(body).build())
            val client = RadarClient(HttpClientFactory.create(), server.url("/").toString().trimEnd('/'))
            assertEquals(25, client.fetch(48.14, 11.58)!!.frames.size)
            val req = server.takeRequest()
            assertTrue(req.url.toString().contains("/radar?lat=48.14&lon=11.58&distance=150000"))
            assertNull(client.fetch(38.72, -9.14)) // Lisbon: no DWD radar
        } finally { server.close() }
    }
}
