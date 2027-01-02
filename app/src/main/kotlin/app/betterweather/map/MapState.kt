package app.betterweather.map

import app.betterweather.core.data.maps.ForecastGrid
import app.betterweather.core.data.maps.ForecastGridClient
import app.betterweather.core.data.maps.GeoBox
import app.betterweather.core.data.maps.Radar
import app.betterweather.core.model.Location
import java.time.ZoneId

/** A map layer, and the forecast variables it needs (each layer downloads only its own). */
enum class MapLayer(val label: String, val variables: List<String>) {
    RAIN("Rain", listOf(ForecastGridClient.RAIN)),
    TEMPERATURE("Temperature", listOf(ForecastGridClient.TEMPERATURE)),
    WIND("Wind", listOf(ForecastGridClient.WIND_SPEED, ForecastGridClient.WIND_DIRECTION)),
}

/** One position of the time slider: a radar picture or a forecast hour. */
data class MapStep(val time: Long, val radarIndex: Int? = null, val hour: Int? = null) {
    val isRadar get() = radarIndex != null
}

data class MapUiState(
    val location: Location,
    /** The place's own time zone; all times on the map are in it. */
    val zone: ZoneId = ZoneId.systemDefault(),
    /** The phone's, shown beside it when the two clocks differ. */
    val phoneZone: ZoneId = ZoneId.systemDefault(),
    val layer: MapLayer = MapLayer.RAIN,
    val radar: Radar? = null,
    val grid: ForecastGrid? = null,
    val now: Long = System.currentTimeMillis() / 1000,
    val index: Int = 0,
    val playing: Boolean = false,
    val loading: Boolean = true,
    val error: String? = null,
) {
    val steps: List<MapStep> get() = MapSteps.build(layer, radar, grid, now)
    val step: MapStep? get() = steps.getOrNull(index.coerceIn(0, (steps.size - 1).coerceAtLeast(0)))
}

object MapSteps {
    /**
     * Rain: every radar picture (about an hour back to an hour ahead), then forecast hours after the
     * last one up to 48 hours. Temperature and wind: forecast hours from the last full hour.
     */
    fun build(layer: MapLayer, radar: Radar?, grid: ForecastGrid?, now: Long): List<MapStep> {
        val out = mutableListOf<MapStep>()
        var after = now - 3600
        if (layer == MapLayer.RAIN && radar != null) {
            radar.frames.forEachIndexed { i, f -> out += MapStep(f.time, radarIndex = i) }
            after = radar.frames.last().time
        }
        if (grid != null) {
            val firstHour = if (layer == MapLayer.RAIN && radar != null) after + 1 else now - now % 3600
            grid.times.forEachIndexed { h, t -> if (t >= firstHour && t <= now + 48 * 3600) out += MapStep(t, hour = h) }
        }
        return out
    }

    /** The step closest to [time]. */
    fun nearest(steps: List<MapStep>, time: Long): Int =
        steps.indices.minByOrNull { kotlin.math.abs(steps[it].time - time) } ?: 0
}

/** When the map's weather has to be fetched again for what is on screen. */
object MapAreas {
    /** Extra area fetched around the screen, as a share of its size on each side. */
    const val MARGIN = 0.35
    /** Zoomed in this far (screen height against the fetched area), fetch again for detail. */
    const val ZOOM_IN = 0.25

    /** True when [have] (the area fetched) doesn't cover [view], or [view] is so much smaller it would look coarse. */
    fun stale(have: GeoBox?, view: GeoBox): Boolean =
        have == null || !have.contains(view) || view.latSpan < have.latSpan * ZOOM_IN
}
