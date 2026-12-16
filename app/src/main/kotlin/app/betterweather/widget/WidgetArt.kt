package app.betterweather.widget

import app.betterweather.settings.t

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.annotation.DrawableRes
import app.betterweather.R
import app.betterweather.core.model.Condition
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Small pictures for the widgets. Widgets can't run custom drawing, so charts are bitmaps. */
object WidgetArt {

    @DrawableRes
    fun icon(c: Condition, night: Boolean): Int = when (c) {
        Condition.CLEAR -> if (night) R.drawable.wx_clear_night else R.drawable.wx_clear_day
        Condition.PARTLY_CLOUDY -> if (night) R.drawable.wx_partly_night else R.drawable.wx_partly_day
        Condition.CLOUDY -> R.drawable.wx_cloudy
        Condition.FOG -> R.drawable.wx_fog
        Condition.DRIZZLE, Condition.RAIN, Condition.HEAVY_RAIN, Condition.SHOWERS -> R.drawable.wx_rain
        Condition.SLEET, Condition.SNOW -> R.drawable.wx_snow
        Condition.THUNDERSTORM -> R.drawable.wx_thunder
    }

    fun describe(c: Condition): String = when (c) {
        Condition.CLEAR -> t("Clear")
        Condition.PARTLY_CLOUDY -> t("Partly cloudy")
        Condition.CLOUDY -> t("Cloudy")
        Condition.FOG -> t("Fog")
        Condition.DRIZZLE -> t("Drizzle")
        Condition.RAIN -> t("Rain")
        Condition.HEAVY_RAIN -> t("Heavy rain")
        Condition.SLEET -> t("Sleet")
        Condition.SNOW -> t("Snow")
        Condition.SHOWERS -> t("Showers")
        Condition.THUNDERSTORM -> t("Thunderstorm")
    }

    /** Colour for a temperature, blue (cold) through teal and green to orange (warm). */
    fun tempColor(t: Double): Int {
        val stops = listOf(-6.0 to 0xFF6F7DFF.toInt(), 0.0 to 0xFF4AA8F2.toInt(), 5.0 to 0xFF38C7B5.toInt(),
            10.0 to 0xFFA2D65A.toInt(), 15.0 to 0xFFF4C542.toInt(), 20.0 to 0xFFF59A3C.toInt(), 26.0 to 0xFFE8573C.toInt())
        if (t <= stops.first().first) return stops.first().second
        for (i in 1 until stops.size) if (t <= stops[i].first) {
            val (a, ca) = stops[i - 1]
            val (b, cb) = stops[i]
            return blend(ca, cb, ((t - a) / (b - a)).toFloat())
        }
        return stops.last().second
    }

    private fun blend(a: Int, b: Int, f: Float): Int {
        fun ch(c: Int, s: Int) = (c shr s) and 0xFF
        fun mix(s: Int) = (ch(a, s) + (ch(b, s) - ch(a, s)) * f).roundToInt()
        return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }

    /**
     * The next hours as an area coloured by temperature: white median line, a soft band where the
     * sources spread, and rain drops along the top where the median expects rain.
     */
    fun curve(w: Int, h: Int, hours: List<WidgetHour>, density: Float, drops: Boolean = true): Bitmap {
        val bmp = Bitmap.createBitmap(max(1, w), max(1, h), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val temps = hours.flatMap { listOfNotNull(it.tempLow, it.tempHigh, it.tempMedian) }
        if (temps.isEmpty() || hours.size < 2) return bmp
        val top = if (drops) 12 * density else 2 * density
        val lo = temps.min() - 1
        val hi = temps.max() + 1
        val n = hours.size
        fun x(i: Int) = i * (w - 1f) / (n - 1)
        fun y(v: Double) = (top + (1 - (v - lo) / (hi - lo)) * (h - top - 2 * density)).toFloat()

        // Area under the median, filled with the temperature colours top to bottom.
        val area = Path()
        var started = false
        hours.forEachIndexed { i, p -> p.tempMedian?.let { v -> if (!started) { area.moveTo(x(i), h.toFloat()); area.lineTo(x(i), y(v)); started = true } else area.lineTo(x(i), y(v)) } }
        area.lineTo(x(n - 1), h.toFloat()); area.close()
        val steps = 6
        val colors = IntArray(steps) { k -> tempColor(hi - (hi - lo) * k / (steps - 1)) }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, top, 0f, h.toFloat(), colors, null, Shader.TileMode.CLAMP)
            alpha = 140
        }
        c.drawPath(area, fill)

        // Band between the sources' 10th and 90th percentiles.
        val band = Path()
        val withBand = hours.mapIndexedNotNull { i, p -> if (p.tempLow != null && p.tempHigh != null) i to p else null }
        if (withBand.size >= 2) {
            band.moveTo(x(withBand[0].first), y(withBand[0].second.tempHigh!!))
            withBand.drop(1).forEach { (i, p) -> band.lineTo(x(i), y(p.tempHigh!!)) }
            withBand.reversed().forEach { (i, p) -> band.lineTo(x(i), y(p.tempLow!!)) }
            band.close()
            c.drawPath(band, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x2EFFFFFF })
        }

        val line = Path()
        started = false
        hours.forEachIndexed { i, p -> p.tempMedian?.let { v -> if (!started) { line.moveTo(x(i), y(v)); started = true } else line.lineTo(x(i), y(v)) } }
        c.drawPath(line, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt(); style = Paint.Style.STROKE; strokeWidth = 2.2f * density
            strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
        })

        if (drops) {
            val dp = Paint(Paint.ANTI_ALIAS_FLAG)
            hours.forEachIndexed { i, p ->
                if (p.rainMedian >= 0.1) {
                    dp.color = 0xFF9FD0FF.toInt()
                    dp.alpha = (255 * min(1.0, 0.45 + p.rainMedian / 2)).toInt()
                    drawDrop(c, x(i), 1.5f * density, 3.2f * density, dp)
                }
            }
        }
        return bmp
    }

    private fun drawDrop(c: Canvas, cx: Float, top: Float, r: Float, p: Paint) {
        val path = Path()
        path.moveTo(cx, top)
        path.cubicTo(cx + r * .75f, top + r, cx + r, top + r * 1.45f, cx + r, top + r * 1.9f)
        path.arcTo(RectF(cx - r, top + r * .9f, cx + r, top + r * 2.9f), 0f, 180f)
        path.cubicTo(cx - r, top + r * 1.45f, cx - r * .75f, top + r, cx, top)
        c.drawPath(path, p)
    }

    /** Rain per hour as rounded bars; dry hours as faint stubs. */
    fun rainBars(w: Int, h: Int, hours: List<WidgetHour>, density: Float, maxMm: Double = 2.4): Bitmap {
        val bmp = Bitmap.createBitmap(max(1, w), max(1, h), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val n = hours.size.coerceAtLeast(1)
        val slot = w / n.toFloat()
        val bw = slot * 0.62f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        hours.forEachIndexed { i, hr ->
            val wet = hr.rainMedian >= 0.1
            val bh = if (wet) max(3 * density, (min(hr.rainMedian, maxMm) / maxMm * h).toFloat()) else 2 * density
            p.color = if (wet) 0xFF9FD0FF.toInt() else 0x59FFFFFF
            val left = i * slot + (slot - bw) / 2
            c.drawRoundRect(RectF(left, h - bh, left + bw, h.toFloat()), bw / 2, bw / 2, p)
        }
        return bmp
    }

    /** Ring of [total] segments, the first [agree] bright: one segment per source. */
    fun ring(size: Int, agree: Int, total: Int, density: Float): Bitmap {
        val bmp = Bitmap.createBitmap(max(1, size), max(1, size), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (total <= 0) return bmp
        val stroke = 4.5f * density
        val r = size / 2f - stroke
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND }
        val gap = if (total > 1) 10f else 0f
        val sweep = 360f / total
        val box = RectF(size / 2f - r, size / 2f - r, size / 2f + r, size / 2f + r)
        for (i in 0 until total) {
            p.color = if (i < agree) 0xF2FFFFFF.toInt() else 0x4DFFFFFF
            c.drawArc(box, -90f + i * sweep + gap / 2, sweep - gap, false, p)
        }
        return bmp
    }

    /** One small dot per source, green when it agrees with the consensus. */
    fun dots(agree: Int, total: Int, density: Float): Bitmap {
        val d = 5 * density
        val gap = 2 * density
        val w = max(1, (total * d + (total - 1) * gap).roundToInt())
        val bmp = Bitmap.createBitmap(w, d.roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until total) {
            p.color = if (i < agree) 0xFF7DFFA8.toInt() else 0x4DFFFFFF
            c.drawCircle(i * (d + gap) + d / 2, d / 2, d / 2, p)
        }
        return bmp
    }

    /** A white arrow pointing where wind from [fromDeg] blows to. */
    fun arrow(fromDeg: Double, size: Int, color: Int = 0xF2FFFFFF.toInt()): Bitmap {
        val s = max(2, size)
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.rotate(((fromDeg + 180) % 360).toFloat(), s / 2f, s / 2f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        val path = Path().apply {
            moveTo(s * .5f, s * .08f); lineTo(s * .84f, s * .5f); lineTo(s * .6f, s * .5f); lineTo(s * .6f, s * .92f)
            lineTo(s * .4f, s * .92f); lineTo(s * .4f, s * .5f); lineTo(s * .16f, s * .5f); close()
        }
        c.drawPath(path, p)
        return bmp
    }

    /** A compass dial: ticks every 30°, an N, and the wind arrow. */
    fun windDial(size: Int, fromDeg: Double?, density: Float): Bitmap {
        val s = max(2, size)
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = s / 2f
        val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x73FFFFFF; strokeWidth = 1.4f * density; strokeCap = Paint.Cap.ROUND }
        for (i in 0 until 12) {
            val a = Math.toRadians(i * 30.0)
            val (sx, sy) = Math.sin(a).toFloat() to -Math.cos(a).toFloat()
            c.drawLine(r + sx * r * .8f, r + sy * r * .8f, r + sx * r * .92f, r + sy * r * .92f, tick)
        }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCFFFFFF.toInt(); textSize = 10 * density; textAlign = Paint.Align.CENTER }
        c.drawText("N", r, r * .38f, text)
        if (fromDeg != null) {
            val a = arrow(fromDeg, (s * .62f).roundToInt())
            c.drawBitmap(a, r - a.width / 2f, r - a.height / 2f, null)
        }
        return bmp
    }

    /** One day's dot: green when the sources agree, amber when they don't. */
    fun dot(agree: Boolean, density: Float): Bitmap {
        val d = (6 * density).roundToInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(d, d, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawCircle(d / 2f, d / 2f, d / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (agree) 0xFF7DFFA8.toInt() else 0xFFFFC14D.toInt() })
        return bmp
    }

    /** A day's low-to-high bar on a shared scale, coloured from cold to warm. */
    fun rangeBar(w: Int, h: Int, low: Double, high: Double, scaleLow: Double, scaleHigh: Double): Bitmap {
        val bmp = Bitmap.createBitmap(max(1, w), max(1, h), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = h / 2f
        c.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x2EFFFFFF })
        val span = (scaleHigh - scaleLow).takeIf { it > 0 } ?: 1.0
        val x0 = ((low - scaleLow) / span * w).toFloat().coerceIn(0f, w.toFloat())
        val x1 = ((high - scaleLow) / span * w).toFloat().coerceIn(x0 + h, w.toFloat())
        c.drawRoundRect(RectF(x0, 0f, x1, h.toFloat()), r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(x0, 0f, x1, 0f, tempColor(low), tempColor(high), Shader.TileMode.CLAMP)
        })
        return bmp
    }

}
