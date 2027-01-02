package app.betterweather.today

import app.betterweather.settings.t

import app.betterweather.settings.Fmt

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.betterweather.compare.FlagBanner
import app.betterweather.core.model.Location
import app.betterweather.ui.theme.LocalDarkTheme
import app.betterweather.ui.theme.SourceColors
import app.betterweather.widget.Sky
import app.betterweather.widget.WidgetArt
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

class TodayActions(
    val onRefresh: () -> Unit = {},
    /** Tapping the place's name: go to Places to pick another. */
    val onPlaces: () -> Unit = {},
    /** A day row: Compare for that day. */
    val onDay: (Location, LocalDate) -> Unit = { _, _ -> },
    /** The disagreement note: that day's source table in Compare. */
    val onFlag: (LocalDate) -> Unit = {},
    /** Tapping the sun times: open or close them. */
    val onSunToggle: () -> Unit = {},
)

/** How the sun times show (from Settings) and whether they are open. */
data class SunView(val style: app.betterweather.settings.SunStyle = app.betterweather.settings.SunStyle.LINE, val open: Boolean = false)

@Composable
fun TodayRoute(actions: TodayActions, vm: TodayViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by app.betterweather.settings.AppSettings.state.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    TodayScreen(state, TodayActions(vm::refresh, actions.onPlaces, actions.onDay, actions.onFlag,
        onSunToggle = { app.betterweather.settings.AppSettings.update(context) { it.copy(sunOpen = !it.sunOpen) } }),
        SunView(settings.sunStyle, settings.sunOpen)) { app.betterweather.update.UpdateBanner() }
}

@Composable
fun TodayScreen(state: TodayUiState, actions: TodayActions, sun: SunView = SunView(), now: Long = System.currentTimeMillis() / 1000,
                banner: @Composable () -> Unit = {}) {
    val d = state.data
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            // The name takes what the time and the button leave, so a long one can't push them out.
            Box(Modifier.weight(1f)) {
                Row(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = actions.onPlaces).padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    app.betterweather.ui.FitText(state.location.name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.headlineSmall)
                    Icon(Icons.Filled.KeyboardArrowDown, t("Choose a place"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            d?.let {
                val at = updatedLabel(it.now.updatedAt, now, state.zone)
                Text(if (state.loading) t("As of %s", at) else at, maxLines = 1,
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // While new data loads behind a forecast that is already shown, the button is a small spinner.
            if (d != null && state.loading) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else IconButton(onClick = actions.onRefresh, enabled = !state.loading) { Icon(Icons.Filled.Refresh, t("Refresh")) }
        }
        banner()
        when {
            d == null && state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            d == null -> Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(state.error ?: t("No forecast available"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = actions.onRefresh, modifier = Modifier.padding(top = 12.dp)) { Text(t("Try again")) }
            }
            else -> Content(state, d, actions, sun, now)
        }
    }
}

/** When the forecast was fetched: "06:55", or "Fri 21:10" when that was another day. */
internal fun updatedLabel(updatedAt: Long, now: Long, zone: java.time.ZoneId): String {
    val day = Instant.ofEpochSecond(updatedAt).atZone(zone).toLocalDate()
    val clock = Fmt.time(updatedAt, zone)
    return if (day == Instant.ofEpochSecond(now).atZone(zone).toLocalDate()) clock
    else day.dayOfWeek.getDisplayName(TextStyle.SHORT, Fmt.locale) + " " + clock
}

@Composable
private fun Content(state: TodayUiState, d: TodayData, actions: TodayActions, sun: SunView, now: Long) {
    val name = { id: String -> SourceColors.shortName(id, state.labels[id] ?: id) }
    LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        state.warnings.firstOrNull()?.let { w -> item { WarningCard(w, state.warnings.size - 1, state.zone) } }
        val line = sun.style == app.betterweather.settings.SunStyle.LINE
        item { SkyCard(d, state.zone, if (line) sun.open else null, actions.onSunToggle, state.changes) { date -> actions.onDay(state.location, date) } }
        d.flags.firstOrNull()?.let { flag ->
            item { FlagBanner(flag, d.flags.drop(1), d.consensusDays.firstOrNull { it.date == flag.date }, name) { actions.onFlag(flag.date) } }
        }
        item { Hours(d, state) }
        if (!line && d.light != null) item {
            SunCard(sun.style, SunDay(d.light, d.dayStart, d.dayLength, state.location.latitude, state.location.longitude, state.zone), now, sun.open,
                actions.onSunToggle)
        }
        item { Days(d, state, actions) }
    }
}

/** The sky card: night blue, sunny blue or rainy grey, kept see-through so it sits lightly on the page. */
@Composable
private fun SkyCard(d: TodayData, zone: java.time.ZoneId, sunOpen: Boolean?, onSunToggle: () -> Unit,
                    changes: app.betterweather.changes.ChangeView? = null, onChanges: (LocalDate) -> Unit = {}) {
    val f = d.now
    val colors = when (f.sky) {
        Sky.NIGHT -> listOf(Color(0xFF2A4170), Color(0xFF14203A))
        Sky.DAY -> listOf(Color(0xFF4F8FD8), Color(0xFF2C5E9E))
        Sky.RAIN -> listOf(Color(0xFF5F6E80), Color(0xFF363F4B))
    }.map { it.copy(alpha = 0.45f) }
    val ink = if (LocalDarkTheme.current) Color.White else MaterialTheme.colorScheme.onSurface
    val muted = ink.copy(alpha = 0.72f)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(colors)).padding(horizontal = 20.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(Fmt.temp(f.tempNow), fontSize = 72.sp, fontWeight = FontWeight.Thin, color = ink, lineHeight = 76.sp)
                Text(WidgetArt.describe(f.conditionNow), style = MaterialTheme.typography.titleMedium, color = ink)
                Text(listOfNotNull("${deg(f.highToday)} / ${deg(f.lowToday)}", f.windNow?.let { "${Fmt.windFromKmh(it)} ${Fmt.windUnit}" }).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium, color = muted, modifier = Modifier.padding(top = 2.dp))
            }
            Image(painterResource(WidgetArt.icon(f.conditionNow, f.nightNow)), null, Modifier.size(96.dp))
        }
        val rain = f.rainStart?.let { t("rain from %s", Fmt.time(it, f.zone)) } ?: t("dry for 12 hours")
        Text(t("%s of %s sources agree", f.agreeNow, f.sourceCount) + " · " + rain, style = MaterialTheme.typography.bodyMedium, color = muted,
            modifier = Modifier.padding(top = 10.dp))
        // The sun line (the default style): sunrise and sunset; a tap shows the twilights too.
        if (sunOpen != null && d.light != null) SunLine(d.light, zone, sunOpen, ink, muted, onSunToggle, Modifier.padding(top = 6.dp))
        // What changed since yesterday, when something did: a tap opens Compare on that day with the list.
        if (changes != null && changes.changes.isNotEmpty()) app.betterweather.changes.ChangeLine(changes, muted, onChanges, Modifier.padding(top = 6.dp))
    }
}

/**
 * Hour tiles: time, sky, temperature and rain chance (shown from 10 %). Sunrise and sunset are thin markers between
 * them, and the hours darken step by step through the twilights after sunset.
 */
@Composable
private fun Hours(d: TodayData, state: TodayUiState) {
    val lat = state.location.latitude
    val lon = state.location.longitude
    val dark = LocalDarkTheme.current
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        val entries: List<Any> = (d.hours + d.sunEvents).sortedBy { timeOf(it) }
        // Each item shades from the light halfway to its left neighbour to the light halfway to its right one, so
        // the strip darkens smoothly across items of any width.
        val times = entries.map(::timeOf)
        LazyRow {
            itemsIndexed(entries, key = { _, it -> if (it is HourTile) "h${it.time}" else "s${timeOf(it)}" }) { i, e ->
                val left = if (i > 0) (times[i - 1] + times[i]) / 2 else times[i] - ((times.getOrNull(1) ?: (times[i] + 3600)) - times[i]) / 2
                val right = if (i < times.lastIndex) (times[i] + times[i + 1]) / 2 else times[i] + (times[i] - (times.getOrNull(i - 1) ?: (times[i] - 3600))) / 2
                val shade = Modifier.background(Brush.horizontalGradient(listOf(hourShade(left, lat, lon, dark), hourShade(right, lat, lon, dark))))
                    .padding(start = if (i == 0) 8.dp else 0.dp, end = if (i == entries.lastIndex) 8.dp else 0.dp, top = 12.dp, bottom = 12.dp)
                if (e is app.betterweather.core.model.Sun.Event) { SunMarker(e, state.zone, shade); return@itemsIndexed }
                val h = e as HourTile
                // A long "Now" ("Сейчас") widens its own tile instead of shrinking, so every hour keeps the same size.
                Column(shade.widthIn(min = 56.dp).padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(if (h == d.hours.first()) t("Now") else Fmt.hour(h.time, state.zone), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                    Image(painterResource(WidgetArt.icon(h.condition, h.night)), WidgetArt.describe(h.condition), Modifier.size(28.dp))
                    Text(deg(h.tempC), style = MaterialTheme.typography.bodyLarge)
                    Text(h.rainChancePct?.takeIf { it >= 10 }?.let { "${it.roundToInt()}%" } ?: " ", style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF4FA3F0))
                }
            }
        }
    }
}

private fun timeOf(e: Any): Long = if (e is HourTile) e.time else (e as app.betterweather.core.model.Sun.Event).time

/** 10 days: icon, low–high bar on a shared scale, and a dot (green: sources agree, amber: they differ). Tap for Compare. */
@Composable
private fun Days(d: TodayData, state: TodayUiState, actions: TodayActions) {
    val lo = d.days.mapNotNull { it.lowC }.minOrNull() ?: 0.0
    val hi = d.days.mapNotNull { it.highC }.maxOrNull() ?: 1.0
    val span = (hi - lo).coerceAtLeast(1.0)
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column {
            Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(t("10 days"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Dot(true); Text(" " + t("agree") + "  ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Dot(false); Text(" " + t("differ"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // Day names: the column is as wide as the longest name ("Aujourd'hui") up to 96 dp; past that all names shrink together.
            val names = d.days.mapIndexed { i, day -> if (i == 0) t("Today") else day.date.dayOfWeek.getDisplayName(TextStyle.SHORT, app.betterweather.settings.Fmt.locale) }
            val nameStyle = MaterialTheme.typography.bodyLarge
            val nameW = app.betterweather.ui.rememberTextWidth(names, nameStyle).coerceIn(52.dp, 96.dp) + 2.dp
            val nameSize = app.betterweather.ui.rememberFitSize(names, nameStyle, nameW)
            d.days.forEachIndexed { i, day ->
                HorizontalDivider()
                Row(Modifier.fillMaxWidth().height(48.dp).clickable { actions.onDay(state.location, day.date) }.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    app.betterweather.ui.FitText(names[i], style = nameStyle.copy(fontSize = nameSize), modifier = Modifier.width(nameW), minSize = nameSize)
                    Image(painterResource(WidgetArt.icon(day.condition, false)), WidgetArt.describe(day.condition), Modifier.size(26.dp))
                    Text(deg(day.lowC), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(34.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                    Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(track)) {
                        val a = (((day.lowC ?: lo) - lo) / span).toFloat()
                        val b = (((day.highC ?: hi) - lo) / span).toFloat()
                        Row(Modifier.fillMaxSize()) {
                            if (a > 0f) Box(Modifier.weight(a).fillMaxSize())
                            Box(Modifier.weight((b - a).coerceAtLeast(0.02f)).fillMaxSize().clip(RoundedCornerShape(3.dp))
                                .background(Brush.horizontalGradient(listOf(Color(0xFF7FB6F0), Color(0xFFFFD58A)))))
                            if (b < 1f) Box(Modifier.weight(1f - b).fillMaxSize())
                        }
                    }
                    Text(deg(day.highC), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(34.dp))
                    Dot(day.agree)
                }
            }
        }
    }
}

/**
 * An official warning above the weather: what, when, from whom. Tap to read DWD's description. Orange whatever the
 * level, so it is never mistaken for the app's own disagreement note.
 */
@Composable
private fun WarningCard(w: app.betterweather.core.data.warnings.Warning, more: Int, zone: java.time.ZoneId) {
    var open by androidx.compose.runtime.saveable.rememberSaveable(w.id) { androidx.compose.runtime.mutableStateOf(false) }
    val german = Fmt.locale.language == "de"
    val day = { t: Long -> Instant.ofEpochSecond(t).atZone(zone).dayOfWeek.getDisplayName(TextStyle.SHORT, Fmt.locale) }
    val span = "${day(w.onset)} ${Fmt.time(w.onset, zone)}" + (w.expires?.let { " – ${day(it)} ${Fmt.time(it, zone)}" } ?: "")
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF5C2E0A))
        .border(1.dp, Color(0xFFE8730C), RoundedCornerShape(16.dp)).clickable { open = !open }.padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text("⚠ " + w.event(german) + if (more > 0) "  +$more" else "", style = MaterialTheme.typography.titleSmall, color = Color(0xFFFFB784))
        Text(span, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFFFDCC2))
        if (open) Text(w.description(german), style = MaterialTheme.typography.bodyMedium, color = Color(0xFFFFDCC2), modifier = Modifier.padding(top = 6.dp))
        Text("Deutscher Wetterdienst", style = MaterialTheme.typography.labelSmall, color = Color(0xFFE0B598), modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun Dot(agree: Boolean) {
    Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(if (agree) Color(0xFF5AD19A) else Color(0xFFFFB44D)))
}

private fun deg(v: Double?) = Fmt.temp(v)
