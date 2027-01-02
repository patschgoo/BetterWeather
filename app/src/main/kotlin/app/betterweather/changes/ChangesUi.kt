package app.betterweather.changes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.betterweather.core.model.Condition
import app.betterweather.settings.Fmt
import app.betterweather.settings.t
import app.betterweather.ui.theme.LocalDarkTheme
import app.betterweather.widget.WidgetArt
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

/** The sky before and after a change, for the small icons in lists: the first changed part, or midday. */
fun icons(c: Change): Pair<Pair<Condition, Boolean>, Pair<Condition, Boolean>>? {
    val part = c.parts.firstOrNull() ?: DayPart.NOON
    val a = c.after.parts.firstOrNull { it.part == part } ?: c.after.parts.firstOrNull() ?: return null
    val b = c.before.parts.firstOrNull { it.part == a.part } ?: return null
    return (b.condition to b.night) to (a.condition to a.night)
}

/** Amber for yesterday's forecast, the same in light and dark. */
private val Yesterday @Composable get() = if (LocalDarkTheme.current) Color(0xFFFFC34D) else Color(0xFFB86E00)

/** One line in the weather card on Today: what changed since yesterday. A tap opens Compare on the first day. */
@Composable
fun ChangeLine(view: ChangeView, ink: Color, onOpen: (LocalDate) -> Unit, modifier: Modifier = Modifier) {
    val first = view.changes.minByOrNull { it.date } ?: return
    val today = view.today
    val text = t("Since yesterday: %s", view.changes.sortedBy { it.date }.joinToString("; ") { ChangeNotes.title(it, today) })
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
        .clickable(role = Role.Button, onClickLabel = t("Open what changed")) { onOpen(first.date) }.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text("⟳ ", color = Yesterday, style = MaterialTheme.typography.bodyMedium)
        Text(text, color = ink, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Compare's card for a day: the day's temperature and rain now (solid) against yesterday's forecast (dashed), then
 * every change since yesterday for the coming days; a tap on one opens that day.
 */
@Composable
fun ChangesCard(view: ChangeView, date: LocalDate, onDay: (LocalDate) -> Unit) {
    val today = view.today
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(t("What changed since yesterday"), style = MaterialTheme.typography.titleSmall)
            val before = view.before
            if (before == null) {
                Text(t("This starts once the app has a forecast from about 24 hours ago."), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Legend(MaterialTheme.colorScheme.primary, false, t("now"))
                Spacer(Modifier.width(14.dp))
                Legend(Yesterday, true, t("yesterday %s", Fmt.time(before.takenAt, view.zone)))
            }
            DayChart(view, before, date)
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            if (view.changes.isEmpty()) Text(t("No changes since yesterday"), style = MaterialTheme.typography.bodyMedium)
            view.changes.sortedBy { it.date }.forEach { c ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { onDay(c.date) }
                    .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(c.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Fmt.locale) + " " + c.date.dayOfMonth + ".",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(56.dp))
                    icons(c)?.let { (b, a) ->
                        Image(painterResource(WidgetArt.icon(b.first, b.second)), null, Modifier.size(22.dp).alpha(0.5f))
                        Text(" → ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Image(painterResource(WidgetArt.icon(a.first, a.second)), null, Modifier.size(22.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(ChangeNotes.title(c, today), style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (c.date == date) androidx.compose.ui.text.font.FontWeight.Bold else null)
                        Text(ChangeNotes.text(c, view.zone), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun Legend(color: Color, dashed: Boolean, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(18.dp, 8.dp)) {
            drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = 2.5.dp.toPx(),
                pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx())) else null)
        }
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Temperature lines and rain bars for [date], now and as forecast yesterday. */
@Composable
private fun DayChart(view: ChangeView, before: Snapshot, date: LocalDate) {
    val zone = view.zone
    val start = date.atStartOfDay(zone).toEpochSecond()
    val end = date.plusDays(1).atStartOfDay(zone).toEpochSecond()
    val now = view.after.hours.filter { it.time in start until end }
    val old = before.hours.filter { it.time in start until end }
    if (now.isEmpty()) return
    val temps = (now + old).mapNotNull { it.tempC }
    val lo = (temps.minOrNull() ?: 0.0) - 1; val hi = (temps.maxOrNull() ?: 1.0) + 1
    val rainMax = maxOf(1.0, (now + old).maxOf { it.rainMm })
    val primary = MaterialTheme.colorScheme.primary
    val amber = Yesterday
    val rainColor = Color(0xFF4F8FE8)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val hours = ((end - start) / 3600).toInt()
    Text(t("Temperature"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Canvas(Modifier.fillMaxWidth().height(90.dp)) {
        val x = { t: Long -> ((t - start) / 3600f + 0.5f) / hours * size.width }
        val y = { v: Double -> (size.height * (1 - (v - lo) / (hi - lo))).toFloat() }
        fun line(hs: List<SnapHour>, color: Color, dashed: Boolean) {
            val p = Path(); var first = true
            hs.forEach { h -> val v = h.tempC ?: return@forEach; if (first) p.moveTo(x(h.time), y(v)) else p.lineTo(x(h.time), y(v)); first = false }
            drawPath(p, color, style = Stroke(width = (if (dashed) 2.dp else 2.5.dp).toPx(),
                pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())) else null))
        }
        drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height))
        line(old, amber, true)
        line(now, primary, false)
    }
    Text(t("Rain") + " (${Fmt.rainUnit}/h)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Canvas(Modifier.fillMaxWidth().height(56.dp)) {
        val w = size.width / hours
        drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height))
        now.forEach { h ->
            if (h.rainMm <= 0.0) return@forEach
            val bh = (h.rainMm / rainMax * size.height).toFloat()
            drawRect(rainColor, Offset((h.time - start) / 3600f * w + w * 0.15f, size.height - bh), Size(w * 0.7f, bh))
        }
        old.forEach { h ->
            if (h.rainMm <= 0.0) return@forEach
            val bh = (h.rainMm / rainMax * size.height).toFloat()
            drawRect(amber, Offset((h.time - start) / 3600f * w + w * 0.15f, size.height - bh), Size(w * 0.7f, bh),
                style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))))
        }
    }
    Row(Modifier.fillMaxWidth()) {
        listOf(0, 6, 12, 18).forEachIndexed { k, h ->
            if (k > 0) Spacer(Modifier.weight(1f))
            Text(Fmt.hour(start + h * 3600L, zone), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.weight(1f))
    }
}

/** For the widget: the day parts that changed since yesterday, with the temperature they had then. */
fun changedParts(view: ChangeView?, parts: List<app.betterweather.widget.DayPart>): List<Double?> {
    if (view?.before == null) return parts.map { null }
    return parts.map { p ->
        val t = p.time - Math.floorMod(p.time, 3600L)
        val b = view.before.at(t) ?: return@map null
        val a = view.after.at(t) ?: return@map null
        val wetFlip = (b.rainMm >= 0.3) != (a.rainMm >= 0.3) && maxOf(b.rainMm, a.rainMm) >= 0.5
        val tb = b.tempC; val ta = a.tempC
        val tempMoved = tb != null && ta != null && kotlin.math.abs(ta - tb) >= 2.0
        if (tempMoved) tb else if (wetFlip) Double.NaN else null
    }
}

/** For the widget: the biggest change in the coming days as one short line, or null. */
fun widgetLine(view: ChangeView?, zone: ZoneId): String? {
    val c = view?.changes?.sortedWith(compareBy({ it.worse != true }, { it.date }))?.firstOrNull() ?: return null
    return ChangeNotes.title(c, view.today)
}
