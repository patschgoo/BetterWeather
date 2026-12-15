package app.betterweather.core.data.places

import app.betterweather.core.data.net.HttpClientFactory
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceSearchTest {
    private val body by lazy { javaClass.getResource("/fixtures/open-meteo-geocoding-lisb.json")!!.readText() }

    @Test fun readsNamesCoordinatesAndWhereTheyAre() {
        val results = PlaceSearch(HttpClientFactory.create()).parse(body)
        assertEquals(5, results.size)
        val lisbon = results.first()
        assertEquals("Lisbon", lisbon.location.name)
        assertEquals(38.72509, lisbon.location.latitude, 1e-6)
        assertEquals("PT", lisbon.location.countryCode)
        assertEquals("Lisbon District, Portugal", lisbon.detail)
        assertEquals("Ohio, United States", results[1].detail)
    }

    @Test fun noResultsAndShortQueries() = runTest {
        val search = PlaceSearch(HttpClientFactory.create())
        assertTrue(search.parse("{\"generationtime_ms\":0.5}").isEmpty())
        assertTrue(search.search("L").isEmpty())
    }

    @Test fun sendsOnlyTheTypedText() = runTest {
        val server = MockWebServer().apply { start() }
        try {
            server.enqueue(MockResponse.Builder().code(200).body(body).build())
            val search = PlaceSearch(HttpClientFactory.create(), server.url("/").toString().trimEnd('/'))
            assertEquals(5, search.search(" Lisb ").size)
            val url = server.takeRequest().url.toString()
            assertTrue(url, url.contains("/v1/search?name=Lisb&count=8"))
        } finally { server.close() }
    }
}
