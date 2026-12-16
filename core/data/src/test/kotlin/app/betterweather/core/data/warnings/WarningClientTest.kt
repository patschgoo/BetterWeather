package app.betterweather.core.data.warnings

import app.betterweather.core.data.net.HttpClientFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WarningClientTest {
    private val client = WarningClient(HttpClientFactory.create())

    private val body = """{"alerts":[{"id":3098634,"alert_id":"2.49.0.0.276.0.DWD.PVW.1","effective":"2026-12-16T11:41:00+00:00",
        "onset":"2026-12-16T19:00:00+00:00","expires":"2026-12-17T09:00:00+00:00","severity":"minor","event_en":"frost","event_de":"FROST",
        "headline_en":"Official WARNING of FROST","headline_de":"Amtliche WARNUNG vor FROST","description_en":"There is a risk of frost.",
        "description_de":"Es tritt leichter Frost auf.","status":"actual"}],"location":{"name":"Gemeinde Garmisch-Partenkirchen"}}"""

    @Test fun parsesBrightSkyAlerts() {
        val w = client.parse(body).single()
        assertEquals("Frost", w.event(german = false))
        assertEquals("Frost", w.event(german = true))
        assertEquals(1797447600L, w.onset)
        assertEquals(1797498000L, w.expires)
        assertEquals("Es tritt leichter Frost auf.", w.description(german = true))
    }

    @Test fun onlyGermany() {
        assertTrue(client.covers(48.14, 11.58, "DE"))
        assertFalse(client.covers(48.2, 16.37, "AT"))
        assertFalse(client.covers(38.72, -9.14, null))
    }
}
