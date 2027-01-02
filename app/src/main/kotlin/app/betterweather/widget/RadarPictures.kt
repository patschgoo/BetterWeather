package app.betterweather.widget

import app.betterweather.core.data.maps.ForecastGridClient
import app.betterweather.places.Places
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import app.betterweather.core.data.maps.GeoQuad
import app.betterweather.core.data.maps.LatLon
import app.betterweather.map.MapArt
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.Style
import org.maplibre.android.snapshotter.MapSnapshotter
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.tan

/** The pictures the radar widgets show: rain now on the map, and the forecast in 3 and 6 hours. */
class RadarPictures(val now: Bitmap?, val nowTime: Long?, val later: List<Pair<Long, Bitmap>>) {
    companion object {
        /** Set by tests to skip the files. */
        @Volatile var override: RadarPictures? = null

        private fun dir(context: Context) = File(context.filesDir, "radar").apply { mkdirs() }

        fun load(context: Context): RadarPictures? {
            override?.let { return it }
            return runCatching {
                val d = dir(context)
                val meta = JSONObject(File(d, "meta.json").readText())
                // Pictures around the place that was yours before: better none until the new ones are there.
                if (!isFor(meta, Places.home(context))) return null
                fun bmp(name: String) = File(d, name).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
                val later = listOf("later1", "later2").mapNotNull { k ->
                    val t = meta.optLong("${k}Time", 0L).takeIf { it > 0 } ?: return@mapNotNull null
                    bmp("$k.png")?.let { t to it }
                }
                RadarPictures(bmp("now.png"), meta.optLong("nowTime", 0L).takeIf { it > 0 }, later)
            }.getOrNull()
        }

        /**
         * Fetches radar (every run) and the forecast grid (at most hourly), draws them onto a cached
         * base map and saves the pictures. The base map is a MapLibre snapshot of OpenFreeMap, made once a month.
         */
        suspend fun refresh(context: Context) {
            val app = context.applicationContext
            val entry = EntryPointAccessors.fromApplication(app, WidgetEntryPoint::class.java)
            val loc = Places.home(context)
            val d = dir(app)
            val base = baseMap(app, d, loc.latitude, loc.longitude) ?: return
            val metaFile = File(d, "meta.json")
            val meta = runCatching { JSONObject(metaFile.readText()) }.getOrNull()?.takeIf { isFor(it, loc) } ?: JSONObject()
            meta.put("lat", loc.latitude).put("lon", loc.longitude)
            val nowSec = System.currentTimeMillis() / 1000

            val measured = runCatching { entry.radarClient().fetch(loc.latitude, loc.longitude) }.getOrNull()?.let { radar ->
                val frame = radar.frames.minByOrNull { kotlin.math.abs(it.time - nowSec) } ?: return@let false
                save(compose(base, MapArt.radar(frame), radar.quad), File(d, "now.png"))
                meta.put("nowTime", frame.time)
                true
            } ?: false
            if (nowSec - meta.optLong("gridAt", 0L) > 3600) {
                runCatching { entry.gridClient().fetch(loc.latitude, loc.longitude, variables = listOf(ForecastGridClient.RAIN)) }.getOrNull()?.let { grid ->
                    listOf("later1" to 3, "later2" to 6).forEach { (k, plus) ->
                        val h = grid.hourAt(nowSec + plus * 3600L)
                        val pic = MapArt.field(grid, grid.rainMm[h], MapArt.RAIN, 230, transparentBelow = 0.1)
                        save(compose(base, pic, grid.quad, small = true), File(d, "$k.png"))
                        meta.put("${k}Time", grid.times[h])
                    }
                    // Without radar (outside Germany) the "now" picture comes from the forecast too.
                    // A radar picture of the last half hour stays through a short outage.
                    if (!measured && nowSec - meta.optLong("nowTime") > 1800) {
                        val h = grid.hourAt(nowSec)
                        save(compose(base, MapArt.field(grid, grid.rainMm[h], MapArt.RAIN, 230, transparentBelow = 0.1), grid.quad), File(d, "now.png"))
                        meta.put("nowTime", grid.times[h])
                    }
                    meta.put("gridAt", nowSec)
                }
            }
            metaFile.writeText(meta.toString())
        }

        /** Whether the saved pictures are of the area around [place]; ones saved before this was noted count as such. */
        internal fun isFor(meta: JSONObject, place: app.betterweather.core.model.Location): Boolean =
            !meta.has("lat") || (meta.optDouble("lat") == place.latitude && meta.optDouble("lon") == place.longitude)

        private fun save(b: Bitmap, f: File) = f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }

        /** Base map plus its projection, in pixels for a lat/lon (Web Mercator, calibrated on the snapshot). */
        class Base(val bitmap: Bitmap, val west: Double, val east: Double, val north: Double, val south: Double) {
            private fun mercY(lat: Double) = ln(tan(PI / 4 + Math.toRadians(lat) / 2))
            fun px(p: LatLon) = PointF(
                ((p.lon - west) / (east - west) * bitmap.width).toFloat(),
                ((mercY(north) - mercY(p.lat)) / (mercY(north) - mercY(south)) * bitmap.height).toFloat(),
            )
        }

        private const val SIZE = 480
        private const val HALF_LAT = 0.75

        private suspend fun baseMap(context: Context, d: File, lat: Double, lon: Double): Base? {
            val halfLon = HALF_LAT / kotlin.math.cos(Math.toRadians(lat))
            val (n, s, w, e) = listOf(lat + HALF_LAT, lat - HALF_LAT, lon - halfLon, lon + halfLon)
            val file = File(d, "base.png")
            val metaFile = File(d, "base.json")
            val cached = runCatching { JSONObject(metaFile.readText()) }.getOrNull()
            val fresh = cached != null && file.exists() && cached.optDouble("lat") == lat && cached.optDouble("lon") == lon &&
                System.currentTimeMillis() - file.lastModified() < 30L * 24 * 3600 * 1000
            if (fresh) {
                BitmapFactory.decodeFile(file.path)?.let { return Base(it, cached!!.getDouble("w"), cached.getDouble("e"), cached.getDouble("n"), cached.getDouble("s")) }
            }
            val bmp = withContext(Dispatchers.Main) {
                MapLibre.getInstance(context)
                withTimeoutOrNull(60_000) {
                    suspendCancellableCoroutine<Bitmap?> { cont ->
                        val options = MapSnapshotter.Options(SIZE, SIZE)
                            .withRegion(LatLngBounds.from(n, e, s, w))
                            .withStyleBuilder(Style.Builder().fromUri("https://tiles.openfreemap.org/styles/dark"))
                            .withLogo(false)
                            .withPixelRatio(1f)
                        val snapshotter = MapSnapshotter(context, options)
                        cont.invokeOnCancellation { snapshotter.cancel() }
                        snapshotter.start({ snap -> if (cont.isActive) cont.resume(snap.bitmap) }, { _ -> if (cont.isActive) cont.resume(null) })
                    }
                }
            } ?: return null
            save(bmp, file)
            metaFile.writeText(JSONObject().put("lat", lat).put("lon", lon).put("n", n).put("s", s).put("w", w).put("e", e).toString())
            return Base(bmp, w, e, n, s)
        }

        /** The base map with [overlay] stretched onto [quad]; [small] pictures are halved for the 3-picture widget. */
        fun compose(base: Base, overlay: Bitmap, quad: GeoQuad, small: Boolean = false): Bitmap {
            val out = base.bitmap.copy(Bitmap.Config.ARGB_8888, true)
            val c = Canvas(out)
            val dst = listOf(quad.northWest, quad.northEast, quad.southEast, quad.southWest).map { base.px(it) }
            val w = overlay.width.toFloat(); val h = overlay.height.toFloat()
            val m = Matrix()
            m.setPolyToPoly(floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h), 0, dst.flatMap { listOf(it.x, it.y) }.toFloatArray(), 0, 4)
            c.drawBitmap(overlay, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { alpha = 235 })
            // Mark the place in the middle.
            val r = out.width / 40f
            c.drawCircle(out.width / 2f, out.height / 2f, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = r / 2.4f; color = 0xFF8AB4F8.toInt() })
            return if (small) Bitmap.createScaledBitmap(out, out.width * 2 / 3, out.height * 2 / 3, true) else out
        }
    }
}
