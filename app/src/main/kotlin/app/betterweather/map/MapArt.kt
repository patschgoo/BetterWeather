package app.betterweather.map

import app.betterweather.settings.Fmt

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import app.betterweather.core.data.maps.ForecastGrid
import app.betterweather.core.data.maps.GeoQuad
import app.betterweather.core.data.maps.LatLon
import app.betterweather.core.data.maps.RadarFrame
import kotlin.math.roundToInt

/** A point drawn on top of the map: an arrow (rotated, scaled) and/or a label. */
data class MapMark(val at: LatLon, val label: String? = null, val arrowDeg: Double? = null, val arrowScale: Double = 1.0)

/** Everything the map draws for one step: a coloured picture laid over [quad], and marks. */
class MapOverlay(val bitmap: Bitmap, val quad: GeoQuad, val marks: List<MapMark>, val key: String)

/** A colour scale with stops; colours between stops are blended. */
class ColorScale(val stops: List<Pair<Double, Int>>) {
    fun at(v: Double): Int {
        if (v <= stops.first().first) return stops.first().second
        if (v >= stops.last().first) return stops.last().second
        val i = stops.indexOfFirst { it.first > v }
        val (a, ca) = stops[i - 1]; val (b, cb) = stops[i]
        val t = ((v - a) / (b - a)).toFloat()
        fun ch(c: Int, s: Int) = (c shr s) and 0xFF
        fun mix(s: Int) = (ch(ca, s) + (ch(cb, s) - ch(ca, s)) * t).roundToInt()
        return (mix(24) shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }
}

object MapArt {
    /** Rain in mm per hour: pale blue drizzle to red downpours. Dry is transparent. */
    val RAIN = ColorScale(listOf(0.1 to 0x80A3D6FF.toInt(), 0.5 to 0xCC4FA3F0.toInt(), 2.0 to 0xE62D6FD6.toInt(),
        5.0 to 0xF0F2D43A.toInt(), 10.0 to 0xF0F08A24.toInt(), 20.0 to 0xF0D6304A.toInt()))
    /**
     * Rain on the dark (blue-grey) map: brighter and more opaque, starting at a light cyan, so even
     * drizzle stands out from the land instead of blending into it.
     */
    val RAIN_DARK = ColorScale(listOf(0.1 to 0xB87FE6FF.toInt(), 0.5 to 0xE04CC4FF.toInt(), 2.0 to 0xF03D8BFF.toInt(),
        5.0 to 0xF5F7DC3C.toInt(), 10.0 to 0xF5FF9A2E.toInt(), 20.0 to 0xF5FF4062.toInt()))

    fun rainScale(dark: Boolean) = if (dark) RAIN_DARK else RAIN

    /** Temperature in °C, purple to orange. */
    val TEMPERATURE = ColorScale(listOf(-12.0 to 0xFF7B3FBF.toInt(), -6.0 to 0xFF5B5FD6.toInt(), -2.0 to 0xFF3D86E0.toInt(),
        0.0 to 0xFF3FB0D8.toInt(), 4.0 to 0xFF53C4A4.toInt(), 10.0 to 0xFF8DD16A.toInt(), 16.0 to 0xFFD8D74A.toInt(),
        22.0 to 0xFFF0B23A.toInt(), 28.0 to 0xFFEF7D35.toInt(), 34.0 to 0xFFD6304A.toInt()))
    /** Wind speed in km/h, calm grey-blue to stormy pink. */
    val WIND = ColorScale(listOf(0.0 to 0xFF5C7A99.toInt(), 10.0 to 0xFF3FA7A0.toInt(), 20.0 to 0xFF7CC160.toInt(),
        30.0 to 0xFFE0CF47.toInt(), 45.0 to 0xFFEF8F35.toInt(), 60.0 to 0xFFD6456A.toInt(), 90.0 to 0xFF9B3FBF.toInt()))

    fun radar(frame: RadarFrame, scale: ColorScale = RAIN): Bitmap {
        val px = IntArray(frame.width * frame.height) { i ->
            val mmh = frame.values[i] * 0.12
            if (mmh < 0.1) 0 else scale.at(mmh)
        }
        return Bitmap.createBitmap(px, frame.width, frame.height, Bitmap.Config.ARGB_8888)
    }

    private fun mercY(lat: Double) = kotlin.math.ln(kotlin.math.tan(Math.PI / 4 + Math.toRadians(lat) / 2))
    private fun latOf(y: Double) = Math.toDegrees(2 * kotlin.math.atan(kotlin.math.exp(y)) - Math.PI / 2)

    /** A grid field smoothly scaled up; [alpha] keeps the base map readable underneath. */
    fun field(grid: ForecastGrid, values: DoubleArray, scale: ColorScale, alpha: Int, size: Int = 180, transparentBelow: Double? = null): Bitmap {
        val px = IntArray(size * size)
        // The map stretches the picture evenly between its corners in its own (Mercator) projection,
        // so rows are spaced the same way; over a big area plain latitude steps would drift north.
        val top = mercY(grid.lats.first()); val bottom = mercY(grid.lats.last())
        val rowLat = DoubleArray(size) { y -> latOf(top + (bottom - top) * y / (size - 1)) }
        for (y in 0 until size) for (x in 0 until size) {
            val lat = rowLat[y]
            val lon = grid.lons.first() + (grid.lons.last() - grid.lons.first()) * x / (size - 1)
            val v = grid.sample(values, lat, lon)
            px[y * size + x] = if (transparentBelow != null && v < transparentBelow / 2) 0
            else {
                val c = scale.at(v)
                // Fade in from half the threshold to twice it, so rain areas get soft edges, not stair steps.
                val fade = if (transparentBelow == null) 1.0 else ((v - transparentBelow / 2) / (transparentBelow * 1.5)).coerceIn(0.0, 1.0)
                val a = if (transparentBelow != null) ((c ushr 24) * alpha / 255 * fade).roundToInt() else alpha
                (a shl 24) or (c and 0xFFFFFF)
            }
        }
        return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
    }

    /** The overlay for one step of a layer, or null while its data is missing. */
    fun overlay(state: MapUiState, dark: Boolean = false): MapOverlay? {
        val step = state.step ?: return null
        val grid = state.grid
        val radar = state.radar
        return when {
            step.radarIndex != null && radar != null ->
                MapOverlay(radar(radar.frames[step.radarIndex], rainScale(dark)), radar.quad, emptyList(), "radar-${step.radarIndex}-$dark-${System.identityHashCode(radar)}")
            step.hour != null && grid != null -> {
                val h = step.hour
                when (state.layer) {
                    MapLayer.RAIN -> MapOverlay(field(grid, grid.rainMm[h], rainScale(dark), 230, transparentBelow = 0.1), grid.quad, emptyList(), "rain-$h-$dark-${System.identityHashCode(grid)}")
                    MapLayer.TEMPERATURE -> MapOverlay(field(grid, grid.temperatureC[h], TEMPERATURE, 150), grid.quad,
                        labelPoints(grid).map { p -> MapMark(p, label = Fmt.temp(grid.sample(grid.temperatureC[h], p.lat, p.lon))) }, "temp-$h-${System.identityHashCode(grid)}")
                    MapLayer.WIND -> MapOverlay(field(grid, grid.windKmh[h], WIND, 150), grid.quad, arrows(grid, h), "wind-$h-${System.identityHashCode(grid)}")
                }
            }
            else -> null
        }
    }

    /** Every other inner grid point gets a temperature number, so they don't crowd. */
    fun labelPoints(grid: ForecastGrid): List<LatLon> =
        (1 until grid.rows - 1 step 2).flatMap { r -> (1 until grid.cols - 1 step 2).map { c -> LatLon(grid.lats[r], grid.lons[c]) } }

    /** One arrow per grid point, pointing where the wind blows to, longer when stronger. */
    fun arrows(grid: ForecastGrid, h: Int): List<MapMark> = (0 until grid.rows).flatMap { r ->
        (0 until grid.cols).map { c ->
            val i = r * grid.cols + c
            val speed = grid.windKmh[h][i]
            MapMark(LatLon(grid.lats[r], grid.lons[c]), label = if (r % 2 == 1 && c % 2 == 1) "${speed.roundToInt()}" else null,
                arrowDeg = (grid.windFromDeg[h][i] + 180) % 360, arrowScale = (0.55 + speed / 60).coerceIn(0.55, 1.4))
        }
    }

    /** White arrow pointing up (north), rotated per mark on the map. */
    fun arrowIcon(density: Float): Bitmap {
        val w = (14 * density).roundToInt(); val h = (28 * density).roundToInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF2FFFFFF.toInt(); strokeWidth = 2.4f * density; strokeCap = Paint.Cap.ROUND }
        val shadow = Paint(p).apply { color = 0x66000000; strokeWidth = 4.4f * density }
        c.drawLine(w / 2f, h - 3 * density, w / 2f, 9 * density, shadow)
        c.drawLine(w / 2f, h - 3 * density, w / 2f, 9 * density, p)
        val head = Path().apply { moveTo(w / 2f, 1f); lineTo(w - 1f, 11 * density); lineTo(1f, 11 * density); close() }
        c.drawPath(head, p)
        return bmp
    }
}
