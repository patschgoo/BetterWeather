package app.betterweather.core.data.accuracy

import app.betterweather.core.data.ForecastRepository
import app.betterweather.core.data.cache.CachedForecast
import app.betterweather.core.data.cache.ForecastCache
import app.betterweather.core.data.net.HttpClientFactory
import app.betterweather.core.data.providers.OpenMeteoProvider
import app.betterweather.core.data.providers.WeatherProvider
import app.betterweather.core.model.AccuracyRules
import app.betterweather.core.model.HourlyPoint
import app.betterweather.core.model.Location
import app.betterweather.core.model.SourceForecast
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AccuracyTest {
    private fun fixture(name: String) =
        checkNotNull(javaClass.getResource("/fixtures/$name")) { "missing fixture $name" }.readText()

    private val manhattan = Location("New York", 40.7128, -74.0060, "US")
    private val munich = Location("Munich", 48.137154, 11.576124, "DE")

    @Test fun brightSkyPastHoursAreStationMeasurements() {
        val r = ObservationClient.parseBrightSky(fixture("brightsky-munich-observed.json"))!!
        assertEquals("dwd", r.station.kind)
        assertTrue(r.station.distanceKm < 25)
        assertTrue(r.hours.size >= 90)
        assertTrue(r.hours.zipWithNext().all { (a, b) -> b.time > a.time })
        assertTrue(r.hours.any { it.wet == true } && r.hours.any { it.wet == false })
        assertTrue(r.hours.all { it.temperatureC != null })
    }

    @Test fun metarTakesTheClosestAirportOneReportPerHour() {
        val r = ObservationClient.parseMetar(fixture("metar-new-york.json"), manhattan, Long.MAX_VALUE - 7200)!!
        // La Guardia is closer to the city centre than JFK.
        assertEquals("New York/La Guardia Arpt", r.station.name)
        assertEquals("metar", r.station.kind)
        assertEquals(96, r.hours.size)
        assertTrue(r.hours.all { it.time % 3600 == 0L })
        assertTrue("the SPECI between two hours is skipped", r.hours.none { it.temperatureC == 99.0 })
        assertEquals(10 * 0.514444 + 0.514444, r.hours[0].windSpeedMs!!, 1e-6)
        // Eight wet reports; the first hour's rain fell before the record starts.
        assertEquals(7, r.hours.count { it.wet == true })
    }

    @Test fun metarTooFarAwayGivesNothing() {
        val boston = Location("Boston", 42.36, -71.06, "US")
        assertNull(ObservationClient.parseMetar(fixture("metar-new-york.json"), boston, Long.MAX_VALUE - 7200))
    }

    @Test fun wetWeatherGroups() {
        assertTrue(ObservationClient.isWet("-RA BR"))
        assertTrue(ObservationClient.isWet("+TSRA"))
        assertTrue(ObservationClient.isWet("-SN"))
        assertTrue(ObservationClient.isWet("-SHRA"))
        assertFalse(ObservationClient.isWet("VCSH"))
        assertFalse(ObservationClient.isWet("BR"))
        assertFalse(ObservationClient.isWet(null))
    }

    @Test fun previousRunsParsePerModel() {
        val models = OpenMeteoProvider.DEFAULT_MODELS.filter { it.apiName in setOf("ecmwf_ifs025", "icon_seamless") }
        val p = PastForecastClient.parse(fixture("open-meteo-previous-runs-munich.json"), models)
        assertEquals(setOf("open-meteo:ecmwf_ifs025", "open-meteo:icon_seamless"), p.keys)
        assertEquals(48, p.getValue("open-meteo:ecmwf_ifs025").size)
        assertEquals(24, p.getValue("open-meteo:icon_seamless").size)
        assertEquals(3.0, p.getValue("open-meteo:ecmwf_ifs025").values.first().windSpeedMs!!, 1e-9)
    }

    /* ---------- the whole loop against a fake network ---------- */

    private lateinit var server: MockWebServer
    private var now = 0L
    private val requests = mutableListOf<String>()

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.target
                requests += path
                return when {
                    path.startsWith("/weather") -> MockResponse.Builder().code(200).body(stationBody()).build()
                    path.startsWith("/v1/forecast") -> MockResponse.Builder().code(200).body(pastBody()).build()
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
    }
    @After fun tearDown() { server.close() }

    private val start = 1_765_000_800L
    private fun hoursBack() = (0 until AccuracyRules.DAYS * 24).map { start + it * 3600L }.filter { it <= now }
    private fun truth(t: Long) = 4.0 + ((t / 3600) % 24) / 4.0

    private fun stationBody(): String {
        val w = hoursBack().joinToString(",") { t ->
            """{"timestamp":"${java.time.Instant.ofEpochSecond(t)}","source_id":1,"temperature":${truth(t)},"wind_speed":10.8,"precipitation":0.0}"""
        }
        return """{"weather":[$w],"sources":[{"id":1,"observation_type":"historical","station_name":"München-Stadt","distance":3800}]}"""
    }

    private fun pastBody(): String {
        val ts = hoursBack()
        fun s(off: Double) = ts.joinToString(",") { "%.2f".format(java.util.Locale.ROOT, truth(it) + off) }
        val zeros = ts.joinToString(",") { "0.0" }
        val wind = ts.joinToString(",") { "3.0" }
        return """{"hourly":{"time":[${ts.joinToString(",")}],
            "temperature_2m_previous_day1_ecmwf_ifs025":[${s(0.3)}],"wind_speed_10m_previous_day1_ecmwf_ifs025":[$wind],"precipitation_previous_day1_ecmwf_ifs025":[$zeros],
            "temperature_2m_previous_day1_gfs_seamless":[${s(3.0)}],"wind_speed_10m_previous_day1_gfs_seamless":[$wind],"precipitation_previous_day1_gfs_seamless":[$zeros],
            "temperature_2m_previous_day1_icon_seamless":[${s(0.2)}],"wind_speed_10m_previous_day1_icon_seamless":[$wind],"precipitation_previous_day1_icon_seamless":[$zeros]}}"""
    }

    private class Cache : ForecastCache {
        val m = mutableMapOf<Pair<String, String>, CachedForecast>()
        override suspend fun get(providerId: String, locationKey: String) = m[providerId to locationKey]
        override suspend fun put(entry: CachedForecast) { m[entry.providerId to entry.locationKey] = entry }
        override suspend fun deleteOlderThan(epochSeconds: Long) {}
    }

    /** Gives every source a flat forecast for the next 48 hours, like a real fetch at [clock]. */
    private class Fake(override val id: String, val sources: List<String>, val clock: () -> Long) : WeatherProvider {
        override val label = id
        override val attribution = ""
        override suspend fun fetch(location: Location) = sources.map { s ->
            val t0 = clock() - clock() % 3600
            SourceForecast(s, s, id, clock(), (0 until 48).map { HourlyPoint(t0 + it * 3600L, temperatureC = 5.0, windSpeedMs = 3.0, precipitationMm = 0.0) },
                localUntil = if (s == "bright-sky") Long.MAX_VALUE else null)
        }
    }

    @Test fun repositoryWeightsSourcesByMeasuredAccuracy() = runTest {
        now = start + 5 * 86_400L
        val base = server.url("/").toString().trimEnd('/')
        val client = HttpClientFactory.create()
        val store = InMemoryAccuracyStore()
        val service = AccuracyService(store, ObservationClient(client, brightSkyUrl = base, metarUrl = base), PastForecastClient(client, base),
            models = OpenMeteoProvider.DEFAULT_MODELS.take(3), clock = { now })
        val repo = ForecastRepository(
            listOf(Fake(OpenMeteoProvider.ID, listOf("open-meteo:ecmwf_ifs025", "open-meteo:gfs_seamless", "open-meteo:icon_seamless")) { now },
                Fake("bright-sky", listOf("bright-sky")) { now }),
            Cache(), clock = { now }, accuracy = service,
        )

        val first = repo.load(munich).forecasts.associateBy { it.sourceId }
        assertEquals(1.0, first.getValue("open-meteo:ecmwf_ifs025").skillWeight!!, 1e-9)
        assertEquals(1.0, first.getValue("open-meteo:icon_seamless").skillWeight!!, 1e-9)
        assertEquals(AccuracyRules.MIN_WEIGHT, first.getValue("open-meteo:gfs_seamless").skillWeight!!, 1e-9)
        // DWD has no history yet: it counts fully, and the fixed "local counts double" no longer applies.
        assertEquals(1.0, first.getValue("bright-sky").weightAt(now + 3600), 1e-9)
        val acc = service.accuracy(munich)!!
        assertEquals("München-Stadt", acc.station!!.name)
        // Not judged yet (missing or "measuring"): the Sources page shows it as still being measured.
        assertTrue(acc.scores.none { it.sourceId == "bright-sky" && !it.measuring })
        // Only the ~10 km square's centre went out.
        assertTrue(requests.any { "lat=48.1&" in it && "lon=11.6&" in it })
        assertTrue(requests.none { "48.137" in it })

        // Its day-ahead hours were logged for later.
        assertTrue(store.logs.keys.any { it.second == "bright-sky" })
        assertFalse(store.logs.keys.any { it.second.startsWith("open-meteo") })

        // Within six hours nothing is fetched again.
        val before = requests.size
        now += 3600
        repo.load(munich, forceRefresh = true)
        assertEquals(before, requests.size)
        assertNotNull(service.accuracy(munich))
    }

    @Test fun noStationKeepsTheFixedRule() = runTest {
        now = start + 5 * 86_400L
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse.Builder().code(if (request.target.startsWith("/weather")) 404 else 204).build()
        }
        val base = server.url("/").toString().trimEnd('/')
        val client = HttpClientFactory.create()
        val service = AccuracyService(InMemoryAccuracyStore(), ObservationClient(client, base, base), PastForecastClient(client, base), clock = { now })
        val repo = ForecastRepository(listOf(Fake("bright-sky", listOf("bright-sky")) { now }), Cache(), clock = { now }, accuracy = service)
        val f = repo.load(munich).forecasts.single()
        assertNull(f.skillWeight)
        assertEquals(SourceForecast.LOCAL_WEIGHT, f.weightAt(now), 1e-9)
    }

    @Test fun aFailedTryIsRepeatedAfterHalfAnHour() = runTest {
        now = start + 5 * 86_400L
        var up = false
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                !up -> MockResponse.Builder().code(503).build()
                request.target.startsWith("/weather") -> MockResponse.Builder().code(200).body(stationBody()).build()
                else -> MockResponse.Builder().code(200).body(pastBody()).build()
            }
        }
        val base = server.url("/").toString().trimEnd('/')
        val client = HttpClientFactory.create()
        val service = AccuracyService(InMemoryAccuracyStore(), ObservationClient(client, base, base), PastForecastClient(client, base),
            models = OpenMeteoProvider.DEFAULT_MODELS.take(3), clock = { now })
        assertNull(service.refreshIfDue(munich))
        up = true
        now += 10 * 60
        assertNull("not at once", service.refreshIfDue(munich))
        now += 21 * 60
        assertNotNull(service.refreshIfDue(munich))
        now += 3600
        assertNull("six hours after one that worked", service.refreshIfDue(munich))
    }
}
