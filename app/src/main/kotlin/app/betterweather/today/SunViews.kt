package app.betterweather.today

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.betterweather.core.model.Sun
import app.betterweather.settings.Fmt
import app.betterweather.settings.SunStyle
import app.betterweather.settings.t
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.sin

/** One day's light at a place: what the sun views draw. */
data class SunDay(val light: Sun.Light, val dayStart: Long, val dayLength: Long, val lat: Double, val lon: Double, val zone: ZoneId) {
    companion object {
        /** Today's light at [lat], [lon] in [zone], worked out on the phone. */
        fun of(lat: Double, lon: Double, zone: ZoneId, now: Long = System.currentTimeMillis() / 1000): SunDay {
            val today = java.time.Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
            val start = today.atStartOfDay(zone).toEpochSecond()
            val len = today.plusDays(1).atStartOfDay(zone).toEpochSecond() - start
            return SunDay(Sun.light(start, lat, lon, len), start, len, lat, lon, zone)
        }
    }
}

/** The sun's yellow, for the sunrise/sunset signs, the arc and its dot. */
val SunYellow = Color(0xFFFFD58A)

/** The light from darkest to brightest: night, astronomical, nautical and civil twilight, day. */
private val LightColors = listOf(Color(0xFF121C30), Color(0xFF1F3157), Color(0xFF304D80), Color(0xFF6B86B8), Color(0xFFA8C9EF))

/** 0 night … 4 day, by how far the sun is below the horizon. */
private fun lightLevel(t: Long, lat: Double, lon: Double): Int {
    val e = Sun.elevation(t, lat, lon)
    return when {
        e >= -0.833 -> 4
        e >= Sun.CIVIL_DEG -> 3
        e >= Sun.NAUTICAL_DEG -> 2
        e >= Sun.ASTRONOMICAL_DEG -> 1
        else -> 0
    }
}

/** How much to darken an hour tile at [t]: none in daylight, up to the darkest once it is fully dark. */
fun hourShade(t: Long, lat: Double, lon: Double, dark: Boolean): Color =
    Color(0xFF0C1426).copy(alpha = Sun.darkness(t, lat, lon) * if (dark) 0.58f else 0.30f)

/** Half a sun on the horizon with an arrow: up for sunrise, down for sunset. */
@Composable
fun SunGlyph(up: Boolean, size: Dp = 18.dp, modifier: Modifier = Modifier, horizon: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Canvas(modifier.size(size)) {
        val u = this.size.width / 24f
        drawArc(SunYellow, 180f, 180f, useCenter = true, topLeft = Offset(5 * u, 10 * u), size = Size(14 * u, 14 * u))
        drawLine(horizon, Offset(2 * u, 18.5f * u), Offset(22 * u, 18.5f * u), strokeWidth = 1.8f * u, cap = StrokeCap.Round)
        val tip = if (up) 2f else 8f
        val tail = if (up) 5f else 5f
        drawLine(SunYellow, Offset(12 * u, 2 * u), Offset(12 * u, 8 * u), strokeWidth = 1.8f * u, cap = StrokeCap.Round)
        drawLine(SunYellow, Offset(9 * u, tail * u), Offset(12 * u, tip * u), strokeWidth = 1.8f * u, cap = StrokeCap.Round)
        drawLine(SunYellow, Offset(15 * u, tail * u), Offset(12 * u, tip * u), strokeWidth = 1.8f * u, cap = StrokeCap.Round)
    }
}

/** A thin marker between the hour tiles: the time, a line and the sunrise or sunset sign. No word, so it is as narrow in every language. */
@Composable
fun SunMarker(e: Sun.Event, zone: ZoneId, modifier: Modifier = Modifier) {
    val word = if (e.sunrise) t("Sunrise") else t("Sunset")
    Column(modifier.widthIn(min = 40.dp).padding(horizontal = 2.dp).semantics(mergeDescendants = true) { contentDescription = word },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(Fmt.time(e.time, zone), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, softWrap = false)
        Box(Modifier.width(1.5.dp).height(30.dp).background(SunYellow.copy(alpha = 0.7f)))
        SunGlyph(e.sunrise, 18.dp)
    }
}

@Composable
private fun Chevron(open: Boolean, tint: Color) =
    Icon(Icons.Filled.KeyboardArrowDown, null, tint = tint, modifier = Modifier.size(22.dp).rotate(if (open) 180f else 0f))

private fun hm(t: Long?, zone: ZoneId) = t?.let { Fmt.time(it, zone) } ?: "–"

/**
 * The line in the weather card: sunrise and sunset; open, two more lines with first light, bright, dark and fully
 * dark. Tapping it opens or closes it.
 */
@Composable
fun SunLine(light: Sun.Light, zone: ZoneId, open: Boolean, ink: Color, muted: Color, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onToggle).padding(vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SunGlyph(true, 18.dp, horizon = muted, modifier = Modifier.semantics { contentDescription = t("Sunrise") })
            Text(hm(light.sunrise, zone), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = ink,
                modifier = Modifier.padding(start = 4.dp, end = 14.dp))
            SunGlyph(false, 18.dp, horizon = muted, modifier = Modifier.semantics { contentDescription = t("Sunset") })
            Text(hm(light.sunset, zone), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = ink,
                modifier = Modifier.padding(start = 4.dp))
            Spacer(Modifier.weight(1f))
            Chevron(open, muted)
        }
        if (open) {
            val style = MaterialTheme.typography.bodyMedium
            app.betterweather.ui.WrapFitText(t("Morning: first light %s · bright %s", hm(light.firstLight, zone), hm(light.light, zone)),
                style = style, color = muted, maxLines = 2, modifier = Modifier.padding(top = 2.dp))
            app.betterweather.ui.WrapFitText(t("Evening: dark %s · fully dark %s", hm(light.dark, zone), hm(light.fullyDark, zone)),
                style = style, color = muted, maxLines = 2)
        }
    }
}

/**
 * One time in a list: its name, the time, and for sunrise and sunset the sign and a stronger weight. Closed, sunrise
 * and sunset show without their name (the sign says it), like the line in the weather card.
 */
private data class TimeRow(val label: String?, val time: String, val sun: Boolean? = null, val name: String = label.orEmpty())

private fun morning(l: Sun.Light, zone: ZoneId, open: Boolean) = listOfNotNull(
    TimeRow(t("First light"), hm(l.firstLight, zone)).takeIf { open },
    TimeRow(t("Bright"), hm(l.light, zone)).takeIf { open },
    TimeRow(t("Sunrise").takeIf { open }, hm(l.sunrise, zone), sun = true, name = t("Sunrise")),
)

private fun evening(l: Sun.Light, zone: ZoneId, open: Boolean) = listOfNotNull(
    TimeRow(t("Sunset").takeIf { open }, hm(l.sunset, zone), sun = false, name = t("Sunset")),
    TimeRow(t("Dark"), hm(l.dark, zone)).takeIf { open },
    TimeRow(t("Fully dark"), hm(l.fullyDark, zone)).takeIf { open },
)

/** The rows of one column; every label in both columns shares one size (the times too) so nothing looks uneven. */
@Composable
private fun TimeRows(rows: List<TimeRow>, labelStyle: androidx.compose.ui.text.TextStyle, timeWidth: Dp) {
    rows.forEach { r ->
        val main = r.sun != null
        val color = if (main) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        val weight = if (main) FontWeight.Medium else null
        Row(Modifier.fillMaxWidth().heightIn(min = 24.dp).semantics(mergeDescendants = true) { contentDescription = "${r.name} ${r.time}" },
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(20.dp)) { if (r.sun != null) SunGlyph(r.sun, 16.dp) }
            if (r.label == null) {
                Text(r.time, style = labelStyle, color = color, fontWeight = weight, maxLines = 1, softWrap = false)
                return@Row
            }
            // A long name may take two lines (only ever between words); the time stays on the first.
            Text(r.label, style = labelStyle, color = color, fontWeight = weight, maxLines = 2, modifier = Modifier.weight(1f).padding(end = 4.dp))
            Box(Modifier.widthIn(min = timeWidth), contentAlignment = Alignment.CenterEnd) {
                Text(r.time, style = labelStyle, color = color, fontWeight = weight, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** Morning and evening side by side ([heads]: with their names above), labels in one shared size. */
@Composable
private fun TimeColumns(l: Sun.Light, zone: ZoneId, open: Boolean, heads: Boolean, gap: Dp = 18.dp, inset: Dp = 0.dp,
                        column: @Composable (Modifier, @Composable () -> Unit) -> Unit = { m, c -> Column(m) { c() } }) {
    val m = morning(l, zone, open)
    val e = evening(l, zone, open)
    val base = MaterialTheme.typography.bodyMedium
    val timeW = app.betterweather.ui.rememberTextWidth((m + e).map { it.time }, base.copy(fontWeight = FontWeight.Medium)) + 6.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // [inset]: the padding inside each column (the tiles' own padding); 20 dp for the sign.
        val col = (maxWidth - gap) / 2 - inset
        // Measured in the bolder weight that sunrise and sunset use, so those fit too.
        val size = app.betterweather.ui.rememberFitSize((m + e).mapNotNull { it.label }.ifEmpty { listOf("") }, base.copy(fontWeight = FontWeight.Medium),
            col - 20.dp - timeW - 6.dp, maxLines = 2) // 2 dp spare for rounding
        val label = base.copy(fontSize = size)
        val headStyle = MaterialTheme.typography.labelSmall
        val headSize = app.betterweather.ui.rememberFitSize(listOf(t("Morning"), t("Evening")).map { it.uppercase(Fmt.locale) }, headStyle, col - 4.dp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            listOf(t("Morning") to m, t("Evening") to e).forEach { (name, rows) ->
                column(Modifier.weight(1f)) {
                    if (heads) Text(name.uppercase(Fmt.locale), style = headStyle.copy(fontSize = headSize), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, softWrap = false, modifier = Modifier.padding(top = 6.dp, bottom = 2.dp))
                    TimeRows(rows, label, timeW)
                }
            }
        }
    }
}

/** The 24-hour light bar: night, the three twilights and day, with a dot for now. */
@Composable
private fun LightBar(d: SunDay, now: Long) {
    val start = d.dayStart
    val len = d.dayLength
    val lat = d.lat
    val lon = d.lon
    val zone = d.zone
    Canvas(Modifier.fillMaxWidth().padding(top = 10.dp).height(12.dp).clip(RoundedCornerShape(6.dp))
        .semantics { contentDescription = t("Daylight") }) {
        val n = 288
        val w = size.width / n
        for (i in 0 until n) {
            val c = LightColors[lightLevel(start + (i + 0.5).toLong() * len / n, lat, lon)]
            drawRect(c, Offset(i * w, 0f), Size(w + 1f, size.height))
        }
        if (now in start until start + len) {
            val x = size.width * (now - start) / len
            drawCircle(Color.White.copy(alpha = 0.25f), size.height * 0.75f, Offset(x, size.height / 2))
            drawCircle(Color.White, size.height / 2, Offset(x, size.height / 2))
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf(0, 6, 12, 18, 24).forEach { h ->
            Text(Fmt.hour(start + h * 3600L, zone), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, softWrap = false)
        }
    }
}

/** The sun's path over the horizon from sunrise to sunset, where it is now, and the twilights fading below. */
@Composable
private fun SunArc(d: SunDay, now: Long) {
    val l = d.light
    val lat = d.lat
    val lon = d.lon
    val rise = l.sunrise
    val set = l.sunset
    val from = l.firstLight ?: (rise ?: d.dayStart) - 7200
    val to = l.fullyDark ?: (set ?: (d.dayStart + d.dayLength)) + 7200
    val line = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().padding(top = 4.dp).height(92.dp).semantics { contentDescription = t("Daylight") }) {
        val pad = 6.dp.toPx()
        val hz = size.height - 16.dp.toPx()
        val band = 14.dp.toPx()
        val x = { t: Long -> pad + (size.width - 2 * pad) * ((t - from).toFloat() / (to - from).coerceAtLeast(1)) }
        // the band under the horizon: the light at each point of the day
        val n = 120
        val bw = (size.width - 2 * pad) / n
        val clip = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(pad, hz, size.width - pad, hz + band, CornerRadius(band / 2))) }
        clipPath(clip) {
            for (i in 0 until n) {
                val t = from + (to - from) * (i + 0.5) / n
                drawRect(LightColors[lightLevel(t.toLong(), lat, lon)].copy(alpha = 0.9f), Offset(pad + i * bw, hz), Size(bw + 1f, band))
            }
        }
        drawLine(line, Offset(pad, hz), Offset(size.width - pad, hz), strokeWidth = 1.dp.toPx())
        if (rise == null || set == null || set <= rise) return@Canvas
        val top = 10.dp.toPx()
        val y = { t: Long -> hz - (hz - top) * sin(PI * (t - rise) / (set - rise)).toFloat() }
        fun path(a: Long, b: Long) = Path().apply {
            val steps = 40
            for (i in 0..steps) { val t = a + (b - a) * i / steps; if (i == 0) moveTo(x(t), y(t)) else lineTo(x(t), y(t)) }
        }
        val nowIn = now.coerceIn(rise, set)
        drawPath(path(rise, set), SunYellow.copy(alpha = 0.35f), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx()))))
        if (nowIn > rise) drawPath(path(rise, nowIn), SunYellow, style = Stroke(2.5f.dp.toPx(), cap = StrokeCap.Round))
        if (now in rise..set) {
            drawCircle(SunYellow.copy(alpha = 0.2f), 13.dp.toPx(), Offset(x(now), y(now)))
            drawCircle(SunYellow, 8.dp.toPx(), Offset(x(now), y(now)))
        }
    }
}

/**
 * The daylight card for the light bar and sun arc styles, or the two Morning/Evening cards. Closed: the picture and
 * sunrise and sunset; open: all six times. Tapping anywhere opens or closes it.
 */
@Composable
fun SunCard(style: SunStyle, d: SunDay, now: Long, open: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val l = d.light
    val zone = d.zone
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    if (style == SunStyle.TILES) {
        TimeColumns(l, zone, open, heads = true, gap = 10.dp, inset = 28.dp) { m, content ->
            // Each column is its own small card.
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = m.clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClick = onToggle)) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) { content() }
            }
        }
        return
    }
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClick = onToggle)) {
        Column(Modifier.padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("Daylight"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                val h = l.daylightSeconds / 3600
                val m = (l.daylightSeconds % 3600) / 60
                Text(t("%s h %s min", h, m), style = MaterialTheme.typography.labelSmall, color = muted, modifier = Modifier.padding(start = 8.dp))
                Chevron(open, muted)
            }
            Column(Modifier.padding(end = 6.dp)) {
                if (style == SunStyle.ARC) SunArc(d, now) else LightBar(d, now)
                TimeColumns(l, zone, open, heads = open)
            }
        }
    }
}
