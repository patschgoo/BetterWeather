package app.betterweather.compare.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.betterweather.compare.ChartData
import app.betterweather.core.consensus.Stat
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** Fixed y range, or null to fit the data. */
data class YRange(val min: Double, val max: Double, val step: Double)

/**
 * One line per source. Lines are faded; the selected source is drawn strong on top and a
 * tap shows its value. Tapping a line selects it, tapping it again clears the selection.
 *
 * With [showConsensus], a shaded band (the middle 80% of sources, or all of them when there
 * are fewer than five) and a bold median line are drawn over the faded sources. A tap on the
 * median, or away from every line, calls [onDay] with the tapped x position.
 */
@Composable
fun LineChart(
    data: ChartData,
    axis: TimeAxis,
    colors: (String) -> Color,
    selected: String?,
    onSelect: (String?) -> Unit,
    format: (Double) -> String,
    sourceName: (String) -> String,
    modifier: Modifier = Modifier,
    height: Dp = 170.dp,
    fixedRange: YRange? = null,
    secondary: ChartData? = null,
    showConsensus: Boolean = false,
    onDay: ((Long) -> Unit)? = null,
    description: String,
) {
    val measurer = rememberTextMeasurer()
    val scheme = MaterialTheme.colorScheme
    var tapped by remember(data) { mutableStateOf<Int?>(null) }
    val range = fixedRange ?: niceRange(data, secondary)

    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .semantics { contentDescription = description }
            .pointerInput(data, selected, showConsensus) {
                detectTapGestures { pos ->
                    val g = Geometry(size.width.toFloat(), size.height.toFloat(), data.times.size, range, density)
                    val i = g.indexAt(pos.x)
                    val medians = if (showConsensus) listOfNotNull(data, secondary)
                        .mapNotNull { c -> c.consensus.getOrNull(i)?.let { st -> MEDIAN to abs(g.y(st.median) - pos.y) } } else emptyList()
                    val best = (data.series + (secondary?.series ?: emptyList()))
                        .mapNotNull { s -> s.values.getOrNull(i)?.let { v -> s.sourceId to abs(g.y(v) - pos.y) } }
                        .plus(medians)
                        .minByOrNull { it.second }
                    val near = best != null && best.second < (if (onDay != null) 16 else 28) * density
                    if (onDay != null && (!near || best?.first == MEDIAN)) {
                        tapped = null
                        onDay(data.times[i])
                    } else if (best != null && near) {
                        tapped = i
                        if (best.first != selected) onSelect(best.first) else onSelect(null)
                    } else {
                        tapped = null
                        onSelect(null)
                    }
                }
            },
    ) {
        val g = Geometry(size.width, size.height, data.times.size, range, density)
        drawGrid(g, axis, range, format, measurer, scheme.onSurfaceVariant, scheme.outlineVariant, scheme.onSurface, scheme.primary)

        val faded = selected != null
        if (showConsensus) {
            val band = scheme.primary.copy(alpha = if (faded) 0.08f else 0.16f)
            secondary?.let { drawBand(g, it.consensus, band) }
            drawBand(g, data.consensus, band)
        }
        val sourceAlpha = when {
            faded -> 0.22f
            showConsensus -> 0.45f
            else -> 0.75f
        }
        fun drawSeries(chart: ChartData, thin: Boolean) {
            for (s in chart.series) {
                if (s.sourceId == selected) continue
                drawLine(g, s.values, colors(s.sourceId), width = if (thin) 1.dp.toPx() else 1.4.dp.toPx(),
                    alpha = sourceAlpha, dashed = thin)
            }
        }
        secondary?.let { drawSeries(it, thin = true) }
        drawSeries(data, thin = false)
        if (showConsensus) {
            val ink = scheme.onSurface.copy(alpha = if (faded) 0.5f else 1f)
            secondary?.let { drawLine(g, it.consensus.map { st -> st?.median }, ink, 2.dp.toPx(), 1f, dashed = true) }
            drawLine(g, data.consensus.map { it?.median }, ink, 2.6.dp.toPx(), 1f, dashed = false)
        }
        if (selected != null) {
            val c = colors(selected)
            secondary?.series?.firstOrNull { it.sourceId == selected }?.let { drawLine(g, it.values, c, 1.8.dp.toPx(), 1f, dashed = true) }
            data.series.firstOrNull { it.sourceId == selected }?.let { s ->
                drawLine(g, s.values, c, 2.8.dp.toPx(), 1f, dashed = false)
                val i = tapped
                val v = i?.let { s.values.getOrNull(it) }
                if (i != null && v != null) drawCallout(g, i, v, c, "${sourceName(selected)} ${format(v)} · ${axis.pointName(i)}", measurer, scheme.inverseSurface, scheme.inverseOnSurface, scheme.surface)
            }
        }
    }
}

private const val MEDIAN = "\u0000median"

/** Fills the area between each position's band edges; gaps where no source has a value. */
private fun DrawScope.drawBand(g: Geometry, stats: List<Stat?>, color: Color) {
    var i = 0
    while (i < stats.size) {
        if (stats[i] == null) { i++; continue }
        var j = i
        while (j + 1 < stats.size && stats[j + 1] != null) j++
        val path = Path()
        path.moveTo(g.x(i), g.y(stats[i]!!.bandHigh))
        for (k in i + 1..j) path.lineTo(g.x(k), g.y(stats[k]!!.bandHigh))
        for (k in j downTo i) path.lineTo(g.x(k), g.y(stats[k]!!.bandLow))
        path.close()
        drawPath(path, color)
        i = j + 1
    }
}

internal class Geometry(val w: Float, val h: Float, val n: Int, val range: YRange, density: Float) {
    val left = 32f * density
    val right = 8f * density
    val top = 6f * density
    val bottom = 18f * density
    val iw = w - left - right
    val ih = h - top - bottom
    fun x(i: Int): Float = left + if (n <= 1) 0f else i * iw / (n - 1)
    fun y(v: Double): Float = top + ((1 - (v - range.min) / (range.max - range.min)) * ih).toFloat()
    fun indexAt(px: Float): Int = if (n <= 1) 0 else ((px - left) / iw * (n - 1)).let { kotlin.math.round(it).toInt() }.coerceIn(0, n - 1)
}

internal fun DrawScope.drawGrid(
    g: Geometry, axis: TimeAxis, range: YRange, format: (Double) -> String, measurer: TextMeasurer,
    textColor: Color, gridColor: Color, strongText: Color, nowColor: Color,
) {
    val small = TextStyle(fontSize = 10.sp, color = textColor)
    // Night shading.
    val colW = if (g.n > 1) g.iw / (g.n - 1) else g.iw
    for (i in 0 until g.n) if (axis.isNight(i)) {
        drawRect(strongText.copy(alpha = 0.04f), Offset(g.x(i) - colW / 2, g.top), Size(colW, g.ih))
    }
    // Horizontal grid lines with labels.
    var v = range.min
    while (v <= range.max + 1e-9) {
        val y = g.y(v)
        drawLine(gridColor.copy(alpha = 0.6f), Offset(g.left, y), Offset(g.w - g.right, y), 1f)
        val t = measurer.measure(format(v), small)
        drawText(t, topLeft = Offset(g.left - t.size.width - 4.dp.toPx(), y - t.size.height / 2))
        v += range.step
    }
    // X labels and day dividers.
    for (i in 0 until g.n) {
        val label = axis.label(i) ?: continue
        val bold = axis.isDayStart(i)
        if (bold) drawLine(gridColor, Offset(g.x(i), g.top), Offset(g.x(i), g.top + g.ih), 1.dp.toPx())
        val t = measurer.measure(label, if (bold) small.copy(fontWeight = FontWeight.Bold, color = strongText) else small)
        val x = (g.x(i) - t.size.width / 2).coerceIn(g.left - 4.dp.toPx(), g.w - t.size.width.toFloat())
        drawText(t, topLeft = Offset(x, g.h - g.bottom + 3.dp.toPx()))
    }
    if (!axis.daily) drawLine(nowColor, Offset(g.left, g.top), Offset(g.left, g.top + g.ih), 1.5.dp.toPx())
}

private fun DrawScope.drawLine(g: Geometry, values: List<Double?>, color: Color, width: Float, alpha: Float, dashed: Boolean) {
    val path = Path()
    var pen = false
    values.forEachIndexed { i, v ->
        if (v == null) { pen = false; return@forEachIndexed }
        val p = Offset(g.x(i), g.y(v))
        if (pen) path.lineTo(p.x, p.y) else path.moveTo(p.x, p.y)
        pen = true
    }
    drawPath(
        path, color.copy(alpha = alpha),
        style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round,
            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())) else null),
    )
}

private fun DrawScope.drawCallout(
    g: Geometry, i: Int, v: Double, color: Color, text: String, measurer: TextMeasurer,
    bg: Color, fg: Color, ring: Color,
) {
    val cx = g.x(i)
    val cy = g.y(v)
    drawCircle(ring, 6.dp.toPx(), Offset(cx, cy))
    drawCircle(color, 4.dp.toPx(), Offset(cx, cy))
    val t = measurer.measure(text, TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = fg))
    val pw = t.size.width + 16.dp.toPx()
    val ph = t.size.height + 6.dp.toPx()
    val px = (cx - pw / 2).coerceIn(g.left, g.w - g.right - pw)
    val above = cy - ph - 10.dp.toPx()
    val py = if (above >= 0f) above else cy + 10.dp.toPx()
    drawRoundRect(bg, Offset(px, py), Size(pw, ph), CornerRadius(ph / 2))
    drawText(t, topLeft = Offset(px + 8.dp.toPx(), py + 3.dp.toPx()))
}

/** A y range that fits the data with round grid steps, about four lines. */
internal fun niceRange(data: ChartData, secondary: ChartData?): YRange {
    val all = (data.series + (secondary?.series ?: emptyList())).flatMap { it.values }.filterNotNull()
    if (all.isEmpty()) return YRange(0.0, 1.0, 0.5)
    var lo = all.min()
    var hi = all.max()
    if (hi - lo < 1e-6) { lo -= 1; hi += 1 }
    val raw = (hi - lo) / 4
    val mag = Math.pow(10.0, floor(Math.log10(raw)))
    val step = listOf(1.0, 2.0, 5.0, 10.0).map { it * mag }.first { it >= raw }
    return YRange(floor(lo / step) * step, ceil(hi / step) * step, step)
}
