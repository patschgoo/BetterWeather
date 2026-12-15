package app.betterweather.core.data.maps

import app.betterweather.core.data.net.HttpClientFactory
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReverseGeocoderTest {
    private val body by lazy { javaClass.getResource("/fixtures/nominatim-reverse-garching.json")!!.readText() }

    @Test fun namesTheTownWithoutItsSuffix() {
        assertEquals("Garching", ReverseGeocoder(HttpClientFactory.create()).parse(body))
    }

    @Test fun sendsOnlyRoundedCoordinates() = runTest {
        val server = MockWebServer().apply { start() }
        try {
            server.enqueue(MockResponse.Builder().code(200).body(body).build())
            val geo = ReverseGeocoder(HttpClientFactory.create(), server.url("/").toString().trimEnd('/'))
            assertEquals("Garching", geo.townAt(48.251234, 11.654321))
            val url = server.takeRequest().url.toString()
            assertTrue(url, url.contains("lat=48.25&lon=11.65&zoom=10"))
        } finally { server.close() }
    }
}
