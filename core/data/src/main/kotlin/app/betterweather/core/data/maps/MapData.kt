package app.betterweather.core.data.maps

/** A point on the map. */
data class LatLon(val lat: Double, val lon: Double)

/** A lat/lon rectangle, such as the part of the map on screen. */
data class GeoBox(val north: Double, val south: Double, val west: Double, val east: Double) {
    val latSpan get() = north - south
    val lonSpan get() = east - west
    val center get() = LatLon((north + south) / 2, (west + east) / 2)

    fun contains(o: GeoBox) = o.north <= north && o.south >= south && o.west >= west && o.east <= east
    fun intersects(o: GeoBox) = o.south < north && o.north > south && o.west < east && o.east > west

    /** The overlap with [o], or null when they don't touch. */
    fun clip(o: GeoBox): GeoBox? = if (!intersects(o)) null
        else GeoBox(minOf(north, o.north), maxOf(south, o.south), maxOf(west, o.west), minOf(east, o.east))

    /** This box made bigger by [f] of its size on every side, kept on the map. */
    fun grown(f: Double) = GeoBox(
        (north + latSpan * f).coerceAtMost(MAX_LAT), (south - latSpan * f).coerceAtLeast(-MAX_LAT),
        (west - lonSpan * f).coerceAtLeast(-180.0), (east + lonSpan * f).coerceAtMost(180.0),
    )

    /** Half the diagonal in metres: the radius that covers the whole box from its centre. */
    fun radiusMetres(): Double {
        val kmLat = latSpan * 111.2
        val kmLon = lonSpan * 111.2 * kotlin.math.cos(Math.toRadians(center.lat))
        return kotlin.math.sqrt(kmLat * kmLat + kmLon * kmLon) / 2 * 1000
    }

    companion object {
        const val MAX_LAT = 80.0
        fun around(lat: Double, lon: Double, halfLat: Double, halfLon: Double) = GeoBox(lat + halfLat, lat - halfLat, lon - halfLon, lon + halfLon)
    }
}

/** The four corners of a picture laid on the map, as the radar grid is not a lat/lon rectangle. */
data class GeoQuad(val northWest: LatLon, val northEast: LatLon, val southEast: LatLon, val southWest: LatLon) {
    /** The smallest lat/lon box around the four corners. */
    val box get() = listOf(northWest, northEast, southEast, southWest).let { c ->
        GeoBox(c.maxOf { it.lat }, c.minOf { it.lat }, c.minOf { it.lon }, c.maxOf { it.lon })
    }
}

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
    val box get() = GeoBox(lats.first(), lats.last(), lons.first(), lons.last())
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
