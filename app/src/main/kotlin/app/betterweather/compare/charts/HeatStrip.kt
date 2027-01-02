package app.betterweather.compare.charts

import app.betterweather.settings.t

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.betterweather.compare.ChartData
import app.betterweather.settings.Fmt

/** Colour steps of the rain strip: below the first threshold a cell is empty. */
class RainScale(val thresholds: List<Double>, private val mm: List<String>, private val inches: List<String>) {
    /** The steps in the unit set in Settings; the steps themselves stay the same. */
    val labels: List<String> get() = if (Fmt.inches) inches else mm

    fun step(v: Double?): Int = if (v == null) -1 else thresholds.indexOfLast { v >= it }

    companion object {
        val HOURLY = RainScale(listOf(0.1, 0.5, 1.0, 2.0), listOf("0.1", "0.5", "1", "2+"), listOf(".004", ".02", ".04", ".08+"))
        val DAILY = RainScale(listOf(0.2, 2.0, 5.0, 10.0), listOf("0.2", "2", "5", "10+"), listOf(".008", ".08", ".2", ".4+"))
        val BLUES = listOf(Color(0xFFA9D4FF), Color(0xFF5AA6F0), Color(0xFF2575D0), Color(0xFF0B4A9A))
    }
}

/**
 * One cell per hour or day, shaded by rain amount: a bold "Median" row on top when
 * [showMedian], then one row per source when [showSources]. Tapping a source's name selects
 * it; tapping a cell calls [onDay] with that column's time.
 */
@Composable
fun HeatStrip(
    data: ChartData,
    axis: TimeAxis,
    names: (String) -> String,
    selected: String?,
    onSelect: (String?) -> Unit,
    scale: RainScale,
    unit: String,
    description: String,
    modifier: Modifier = Modifier,
    showMedian: Boolean = false,
    showSources: Boolean = true,
    onDay: ((Long) -> Unit)? = null,
) {
    val measurer = rememberTextMeasurer()
    val scheme = MaterialTheme.colorScheme
    val rowH = 14.dp
    val empty = scheme.onSurface.copy(alpha = 0.05f)
    val sourceRows = if (showSources) data.series else emptyList()
    val medianGap = if (showMedian && showSources) 5.dp else 0.dp
    val rows = sourceRows.size + if (showMedian) 1 else 0
    Canvas(
        modifier
            .fillMaxWidth()
            .height(rowH * rows + medianGap + 18.dp)
            .semantics { contentDescription = description }
            .pointerInput(data, selected, showMedian, showSources) {
                detectTapGestures { pos ->
                    val labelW = 74.dp.toPx()
                    val n = data.times.size
                    val cw = (size.width - labelW - 4.dp.toPx()) / n
                    if (pos.x >= labelW && onDay != null) {
                        val i = ((pos.x - labelW) / cw).toInt().coerceIn(0, n - 1)
                        onDay(data.times[i])
                        return@detectTapGestures
                    }
                    var y = pos.y
                    if (showMedian) y -= (rowH + medianGap).toPx()
                    if (y < 0) return@detectTapGestures
                    val id = sourceRows.getOrNull((y / rowH.toPx()).toInt())?.sourceId ?: return@detectTapGestures
                    onSelect(if (id == selected) null else id)
                }
            },
    ) {
        val labelW = 74.dp.toPx()
        val n = data.times.size
        val cw = (size.width - labelW - 4.dp.toPx()) / n
        val rh = rowH.toPx()
        val small = TextStyle(fontSize = 10.sp, color = scheme.onSurface)
        var y0 = 0f
        fun row(label: String, values: List<Double?>, bold: Boolean, strong: Boolean) {
            val t = measurer.measure(label, if (bold) small.copy(fontWeight = FontWeight.Bold) else small)
            drawText(t, topLeft = Offset(labelW - 6.dp.toPx() - t.size.width, y0 + (rh - t.size.height) / 2))
            values.forEachIndexed { i, v ->
                val step = scale.step(v)
                val color = if (step < 0) empty else RainScale.BLUES[step].copy(alpha = if (strong) 1f else 0.35f)
                drawRoundRect(color, Offset(labelW + i * cw, y0 + 1.dp.toPx()), Size(cw - 0.8f, rh - 2.dp.toPx()), CornerRadius(1.5.dp.toPx()))
            }
            y0 += rh
        }
        if (showMedian) {
            row(t("Median"), data.consensus.map { it?.median }, bold = true, strong = true)
            if (showSources) {
                y0 += medianGap.toPx()
                drawLine(scheme.outlineVariant, Offset(labelW, y0 - medianGap.toPx() / 2), Offset(size.width, y0 - medianGap.toPx() / 2), 1f)
            }
        }
        sourceRows.forEach { s ->
            row(names(s.sourceId), s.values, bold = selected == s.sourceId, strong = selected == null || selected == s.sourceId)
        }
        val axisStyle = TextStyle(fontSize = 10.sp, color = scheme.onSurfaceVariant)
        for (i in 0 until n) {
            val label = axis.label(i) ?: continue
            val bold = axis.isDayStart(i)
            if (bold) drawLine(scheme.outlineVariant, Offset(labelW + i * cw - 0.5f, 0f), Offset(labelW + i * cw - 0.5f, y0), 1f)
            val t = measurer.measure(label, if (bold) axisStyle.copy(fontWeight = FontWeight.Bold, color = scheme.onSurface) else axisStyle)
            val x = (labelW + i * cw + cw / 2 - t.size.width / 2).coerceAtMost(size.width - t.size.width)
            drawText(t, topLeft = Offset(x, y0 + 3.dp.toPx()))
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        Text(unit, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        scale.labels.forEachIndexed { i, l ->
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(12.dp, 9.dp).background(RainScale.BLUES[i], RoundedCornerShape(2.dp)))
            Spacer(Modifier.width(4.dp))
            Text(l, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        }
    }
}
