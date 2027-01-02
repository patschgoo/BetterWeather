package app.betterweather.core.data.providers

import app.betterweather.core.model.placeZone
import app.betterweather.core.data.net.HttpClientFactory
import app.betterweather.core.model.Condition
import app.betterweather.core.model.Location
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class OpenMeteoProviderTest {
    private lateinit var server: MockWebServer
    private val munich = Location("Munich", 48.137154, 11.576124, "DE")
    private val now = 1_765_850_000L

    private fun fixture(name: String) =
        checkNotNull(javaClass.getResource("/fixtures/$name")) { "missing fixture $name" }.readText()

    private fun provider(models: List<OpenMeteoProvider.Model> = OpenMeteoProvider.DEFAULT_MODELS) =
        OpenMeteoProvider(
            client = HttpClientFactory.create(),
            baseUrl = server.url("/").toString().trimEnd('/'),
            models = models,
            clock = { now },
        )

    @Before fun setUp() { server = MockWebServer().apply { start() } }
    @After fun tearDown() { server.close() }

    @Test fun parsesOneForecastPerModel() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body(fixture("open-meteo-munich-7-models.json")).build())

        val result = provider().fetch(munich)

        assertEquals(7, result.size)
        assertEquals(
            listOf("ECMWF", "GFS", "ICON", "Météo-France", "UK Met Office", "GEM", "JMA"),
            result.map { it.label },
        )
        result.forEach {
            assertEquals("open-meteo", it.providerId)
            assertTrue(it.sourceId.startsWith("open-meteo:"))
            assertEquals(now, it.fetchedAt)
        }
        val ecmwf = result.first { it.sourceId == "open-meteo:ecmwf_ifs025" }
        assertEquals(48, ecmwf.hourly.size)
        assertEquals(1_765_843_200L, ecmwf.hourly.first().time)
        assertTrue(ecmwf.hourly.zipWithNext().all { (a, b) -> b.time - a.time == 3600L })
    }

    @Test fun keepsValuesInInternalUnits() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body(fixture("open-meteo-munich-7-models.json")).build())

        val icon = provider().fetch(munich).first { it.label == "ICON" }
        val p = icon.hourly[30] // inside the rainy spell of the fixture
        assertTrue("temperature plausible: ${p.temperatureC}", p.temperatureC!! in -10.0..15.0)
        assertTrue(p.precipitationMm!! >= 0.0)
        assertTrue(p.precipitationProbabilityPct!! in 0.0..100.0)
        assertTrue("wind in m/s: ${p.windSpeedMs}", p.windSpeedMs!! in 0.0..20.0)
        assertTrue(p.cloudCoverPct!! in 0.0..100.0)
        assertTrue(p.condition == Condition.RAIN || p.condition == Condition.DRIZZLE)
    }

    @Test fun missingVariablesBecomeNull() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body(fixture("open-meteo-munich-7-models.json")).build())

        val result = provider().fetch(munich)
        val ecmwf = result.first { it.label == "ECMWF" }
        assertTrue(ecmwf.hourly.all { it.precipitationProbabilityPct == null })
        val jma = result.first { it.label == "JMA" }
        assertTrue(jma.hourly.all { it.windGustMs == null })
    }

    @Test fun dropsHoursPastAModelsHorizon() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body(fixture("open-meteo-munich-7-models.json")).build())

        val result = provider().fetch(munich)
        assertEquals(40, result.first { it.label == "UK Met Office" }.hourly.size)
        assertEquals(36, result.first { it.label == "JMA" }.hourly.size)
    }

    @Test fun sendsTheRightQuery() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body(fixture("open-meteo-munich-7-models.json")).build())

        provider().fetch(munich)

        val url = server.takeRequest().url
        assertEquals("/v1/forecast", url.encodedPath)
        assertEquals("48.137154", url.queryParameter("latitude"))
        assertEquals("ms", url.queryParameter("wind_speed_unit"))
        assertEquals("unixtime", url.queryParameter("timeformat"))
        assertEquals("10", url.queryParameter("forecast_days"))
        assertTrue(url.queryParameter("models")!!.split(",").containsAll(listOf("ecmwf_ifs025", "icon_seamless")))
        assertTrue(url.queryParameter("hourly")!!.contains("precipitation_probability"))
    }

    @Test fun singleModelResponseHasNoSuffix() = runTest {
        val body = """
            {"hourly":{"time":[1765843200,1765846800],
              "temperature_2m":[1.5,2.0],"precipitation":[0.0,0.2],"wind_speed_10m":[3.0,3.4],
              "weather_code":[0,61]}}
        """.trimIndent()
        server.enqueue(MockResponse.Builder().code(200).body(body).build())

        val result = provider(listOf(OpenMeteoProvider.Model("icon_seamless", "ICON"))).fetch(munich)

        assertEquals(1, result.size)
        assertEquals(listOf(1.5, 2.0), result[0].hourly.map { it.temperatureC })
        assertEquals(Condition.RAIN, result[0].hourly[1].condition)
        assertNull(result[0].hourly[0].cloudCoverPct)
    }

    @Test fun keepsThePlacesTimeZone() = runTest {
        val body = """{"timezone":"Europe/Lisbon","hourly":{"time":[1765843200],"temperature_2m":[14.0]}}"""
        server.enqueue(MockResponse.Builder().code(200).body(body).build())
        val result = provider(listOf(OpenMeteoProvider.Model("icon_seamless", "ICON"))).fetch(munich)
        assertEquals("Europe/Lisbon", result[0].timeZone)
        assertEquals(java.time.ZoneId.of("Europe/Lisbon"), result.placeZone())
        assertEquals("auto", server.takeRequest().url.queryParameter("timezone"))
    }

    /** Open-Meteo sums rain over the hour before a time; the app keeps it at the start of that hour. */
    @Test fun rainBelongsToTheHourItStartsIn() {
        val body = """{"hourly":{"time":[1765843200,1765846800,1765850400],"temperature_2m":[1.0,2.0,3.0],
            "precipitation":[0.0,1.2,0.0],"precipitation_probability":[5,80,10],"weather_code":[3,61,3]}}"""
        val h = provider().parse(body, listOf(OpenMeteoProvider.Model("icon_seamless", "ICON"))).single().hourly
        assertEquals(listOf(1.0, 2.0, 3.0), h.map { it.temperatureC })
        assertEquals(listOf(1.2, 0.0, null), h.map { it.precipitationMm })
        assertEquals(listOf(80.0, 10.0, null), h.map { it.precipitationProbabilityPct })
        assertEquals(Condition.RAIN, h[0].condition)
    }

    /** India, Nepal, Newfoundland: the hours come back at :30 or :45 UTC and must line up with the other sources. */
    @Test fun zonesOffTheFullHourLineUpWithUtcHours() {
        val hour = 1_765_843_200L
        listOf(19_800L to 1800L, 20_700L to 2700L, -12_600L to -1800L, 3_600L to 0L, -18_000L to 0L).forEach { (offset, shift) ->
            assertEquals(shift, OpenMeteoProvider.hourShift(offset))
            val body = """{"utc_offset_seconds":$offset,"hourly":{"time":[${hour - shift}],"temperature_2m":[20.0]}}"""
            val h = provider().parse(body, listOf(OpenMeteoProvider.Model("icon_seamless", "ICON"))).single().hourly
            assertEquals(hour, h.single().time)
        }
    }

    @Test fun modelWithNoDataIsLeftOut() = runTest {
        val body = """
            {"hourly":{"time":[1765843200],
              "temperature_2m_icon_seamless":[1.5],
              "temperature_2m_jma_seamless":[null]}}
        """.trimIndent()
        server.enqueue(MockResponse.Builder().code(200).body(body).build())

        val result = provider(
            listOf(OpenMeteoProvider.Model("icon_seamless", "ICON"), OpenMeteoProvider.Model("jma_seamless", "JMA")),
        ).fetch(munich)

        assertEquals(listOf("ICON"), result.map { it.label })
    }

    @Test fun errorResponseGivesReadableMessage() = runTest {
        server.enqueue(
            MockResponse.Builder().code(429)
                .body("""{"error":true,"reason":"Daily API request limit exceeded. Please try again tomorrow."}""")
                .build(),
        )
        try {
            provider().fetch(munich)
            fail("expected ProviderException")
        } catch (e: ProviderException) {
            assertEquals("open-meteo", e.providerId)
            assertEquals("Daily API request limit exceeded. Please try again tomorrow.", e.message)
        }
    }

    @Test fun garbageBodyGivesProviderException() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body("<html>oops</html>").build())
        try {
            provider().fetch(munich)
            fail("expected ProviderException")
        } catch (e: ProviderException) {
            assertEquals("open-meteo", e.providerId)
        }
    }

    @Test fun sendsUserAgent() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body(fixture("open-meteo-munich-7-models.json")).build())
        provider().fetch(munich)
        val ua = server.takeRequest().headers["User-Agent"]!!
        assertTrue(ua, ua.startsWith("BetterWeather/") && ua.contains("github.com/patschgoo/BetterWeather"))
    }

    @Test fun regionalModelsOnlyAtHome() {
        val p = OpenMeteoProvider(HttpClientFactory.create())
        fun extra(place: Location) = p.modelsFor(place).map { it.apiName } - OpenMeteoProvider.DEFAULT_MODELS.map { it.apiName }.toSet()
        assertEquals(emptyList<String>(), extra(Location("Kampala", 0.3476, 32.5825, "UG")))
        assertEquals(emptyList<String>(), extra(Location("Tokyo", 35.6762, 139.6503, "JP")))
        assertEquals(emptyList<String>(), extra(munich))
        assertEquals(listOf("ncep_nbm_conus"), extra(Location("New York", 40.7128, -74.006, "US")))
        assertEquals(listOf("meteoswiss_icon_seamless"), extra(Location("Zürich", 47.3769, 8.5417, "CH")))
        assertEquals(listOf("knmi_harmonie_arome_europe"), extra(Location("Amsterdam", 52.37, 4.89, null)))
        assertEquals(listOf("cma_grapes_global"), extra(Location("Beijing", 39.9, 116.4, "CN")))
        // Inside the US box but in Canada.
        assertEquals(emptyList<String>(), extra(Location("Toronto", 43.65, -79.38, "CA")))
    }

    @Test fun nationalModelIsLocalAtHomeForTwoDays() {
        val body = """
            {"hourly":{"time":[1765843200],
              "temperature_2m_ecmwf_ifs025":[1.0],
              "temperature_2m_jma_seamless":[2.0]}}
        """.trimIndent()
        val models = listOf(OpenMeteoProvider.DEFAULT_MODELS[0], OpenMeteoProvider.DEFAULT_MODELS.first { it.apiName == "jma_seamless" })
        val p = provider(models)
        val tokyo = p.parse(body, models, Location("Tokyo", 35.6762, 139.6503, "JP"))
        assertNull(tokyo.first { it.label == "ECMWF" }.localUntil)
        assertEquals(now + 48 * 3600L, tokyo.first { it.label == "JMA" }.localUntil)
        val kampala = p.parse(body, models, Location("Kampala", 0.3476, 32.5825, "UG"))
        assertTrue(kampala.all { it.localUntil == null })
    }
}
