package app.betterweather.core.data.maps

/** A point on the map. */
data class LatLon(val lat: Double, val lon: Double)

/** The four corners of a picture laid on the map, as the radar grid is not a lat/lon rectangle. */
data class GeoQuad(val northWest: LatLon, val northEast: LatLon, val southEast: LatLon, val southWest: LatLon)

/** One radar picture: [values] row by row from the north-west corner, in 0.01 mm per 5 minutes. */
class RadarFrame(val time: Long, val width: Int, val height: Int, val values: IntArray) {
    /** Rain rate in mm per hour at a grid cell. */
    fun mmPerHour(x: Int, y: Int): Double = values[y * width + x] * 0.01 * 12
}

/** DWD radar frames for an area: about an hour measured and the next hour's nowcast, every 5 minutes. */
data class Radar(val frames: List<RadarFrame>, val quad: GeoQuad)

/**
 * The median of the forecast models on a regular lat/lon grid, hour by hour.
 * Arrays are indexed [hour][row * cols + col]; row 0 is the northern edge.
 */
class ForecastGrid(
    val times: List<Long>,
    val lats: DoubleArray,
    val lons: DoubleArray,
    val temperatureC: List<DoubleArray>,
    val rainMm: List<DoubleArray>,
    val windKmh: List<DoubleArray>,
    /** Direction the wind blows from, degrees clockwise from north. */
    val windFromDeg: List<DoubleArray>,
    val modelCount: Int,
) {
    val rows get() = lats.size
    val cols get() = lons.size
    val quad get() = GeoQuad(LatLon(lats.first(), lons.first()), LatLon(lats.first(), lons.last()),
        LatLon(lats.last(), lons.last()), LatLon(lats.last(), lons.first()))

    /** Index of the hour at or just before [time]. */
    fun hourAt(time: Long): Int = times.indexOfLast { it <= time }.coerceAtLeast(0)

    /** Bilinear value of [field] at a point inside the grid. */
    fun sample(field: DoubleArray, lat: Double, lon: Double): Double {
        val fy = ((lats.first() - lat) / (lats.first() - lats.last()) * (rows - 1)).coerceIn(0.0, rows - 1.0)
        val fx = ((lon - lons.first()) / (lons.last() - lons.first()) * (cols - 1)).coerceIn(0.0, cols - 1.0)
        val x0 = fx.toInt().coerceAtMost(cols - 2); val y0 = fy.toInt().coerceAtMost(rows - 2)
        val tx = fx - x0; val ty = fy - y0
        fun v(x: Int, y: Int) = field[y * cols + x]
        return (v(x0, y0) * (1 - tx) + v(x0 + 1, y0) * tx) * (1 - ty) + (v(x0, y0 + 1) * (1 - tx) + v(x0 + 1, y0 + 1) * tx) * ty
    }
}
