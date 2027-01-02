package app.betterweather.map

import app.betterweather.settings.t

import app.betterweather.settings.Fmt

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.betterweather.core.data.maps.LatLon
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

@Composable
fun MapRoute(vm: MapViewModel = hiltViewModel()) {
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.start() }
    val state by vm.state.collectAsStateWithLifecycle()
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    MapScreen(state, onLayer = vm::setLayer, onSeek = vm::seek, onPlay = vm::togglePlay, onRetry = vm::load) { overlay ->
        MapLibreMap(LatLon(state.location.latitude, state.location.longitude), overlay, dark, Modifier.fillMaxSize(), onViewport = vm::onViewport)
    }
}

/** The Map tab: full-screen map, layer chips on top, time slider and colour key at the bottom. [map] draws the map itself. */
@Composable
fun MapScreen(
    state: MapUiState,
    onLayer: (MapLayer) -> Unit,
    onSeek: (Int) -> Unit,
    onPlay: () -> Unit,
    onRetry: () -> Unit,
    map: @Composable (MapOverlay?) -> Unit,
) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val overlay = remember(state.layer, state.index, state.radar, state.grid, dark) { MapArt.overlay(state, dark) }
    Box(Modifier.fillMaxSize()) {
        map(overlay)
        Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 3.dp) {
                Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.LocationOn, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Text(state.location.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (state.loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MapLayer.entries.forEach { l ->
                    FilterChip(selected = state.layer == l, onClick = { onLayer(l) }, label = { Text(t(l.label)) },
                        colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh))
                }
            }
            state.error?.let { msg ->
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.errorContainer) {
                    Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(msg, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = onRetry) { Text(t("Try again")) }
                    }
                }
            }
        }
        TimeSheet(state, onSeek, onPlay, Modifier.align(Alignment.BottomCenter))
    }
}

private val PauseIcon: ImageVector = ImageVector.Builder("Pause", 24.dp, 24.dp, 24f, 24f).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(7f, 5f); lineTo(10f, 5f); lineTo(10f, 19f); lineTo(7f, 19f); close()
        moveTo(14f, 5f); lineTo(17f, 5f); lineTo(17f, 19f); lineTo(14f, 19f); close()
    }
}.build()

internal fun stepTitle(state: MapUiState, time: Long): String {
    val z = Instant.ofEpochSecond(time).atZone(state.zone)
    val clock = Fmt.time(z)
    val today = Instant.ofEpochSecond(state.now).atZone(state.zone).toLocalDate()
    return when {
        abs(time - state.now) < 150 -> t("Now, %s", clock)
        z.toLocalDate() == today -> clock
        else -> z.dayOfWeek.getDisplayName(TextStyle.SHORT, app.betterweather.settings.Fmt.locale) + " " + clock
    }
}

/** True when the place's clock and the phone's show different times at [time]. */
internal fun otherClock(state: MapUiState, time: Long): Boolean = Instant.ofEpochSecond(time).let {
    state.zone.rules.getOffset(it) != state.phoneZone.rules.getOffset(it)
}

/** "Your time 15:00", with the weekday when it is another day there than at the place. */
internal fun yourTime(state: MapUiState, time: Long): String {
    val here = Instant.ofEpochSecond(time).atZone(state.phoneZone)
    val sameDay = here.toLocalDate() == Instant.ofEpochSecond(time).atZone(state.zone).toLocalDate()
    return t("Your time %s", if (sameDay) Fmt.time(here) else here.dayOfWeek.getDisplayName(TextStyle.SHORT, Fmt.locale) + " " + Fmt.time(here))
}

/** The small line under the time, fullest first. */
internal fun subtitles(state: MapUiState, step: MapStep): List<String> {
    val source = stepSubtitle(state, step)
    if (!otherClock(state, step.time)) return listOf(source)
    val yours = yourTime(state, step.time)
    return listOf("$yours · " + if (step.isRadar) source else t("median of %s models", state.grid?.modelCount ?: 0), yours)
}

internal fun stepSubtitle(state: MapUiState, step: MapStep): String = when {
    step.isRadar && step.time <= state.now + 150 -> t("Rain radar (DWD), measured")
    step.isRadar -> t("Rain radar (DWD), next hour")
    else -> t("Forecast · median of %s models", state.grid?.modelCount ?: 0)
}

@Composable
private fun TimeSheet(state: MapUiState, onSeek: (Int) -> Unit, onPlay: () -> Unit, modifier: Modifier) {
    val steps = state.steps
    val step = state.step
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 6.dp) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledIconButton(onClick = onPlay, enabled = steps.size > 1, modifier = Modifier.size(44.dp)) {
                    Icon(if (state.playing) PauseIcon else Icons.Filled.PlayArrow, if (state.playing) t("Pause") else t("Play"))
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(step?.let { stepTitle(state, it.time) } ?: t("Map"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.alignByBaseline())
                        if (step != null && otherClock(state, step.time)) Text(t("Local time"), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary, modifier = Modifier.alignByBaseline())
                    }
                    app.betterweather.ui.FitText(step?.let { subtitles(state, it) } ?: listOf(if (state.loading) t("Loading the map…") else t("No map data")),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (steps.size > 1) {
                Slider(
                    value = state.index.toFloat(), onValueChange = { onSeek(kotlin.math.round(it).toInt()) },
                    // Continuous track: with up to 75 positions, tick marks would only clutter it.
                    valueRange = 0f..(steps.size - 1).toFloat(),
                    modifier = Modifier.semantics { stateDescription = step?.let { stepTitle(state, it.time) } ?: "" },
                )
                RadarForecastBar(steps)
                Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                    val marks = listOf(0, steps.size / 3, 2 * steps.size / 3, steps.size - 1).distinct()
                    marks.forEachIndexed { k, i ->
                        if (k > 0) Spacer(Modifier.weight(1f))
                        Text(stepTitle(state, steps[i].time), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Legend(state.layer, Modifier.padding(top = 8.dp))
            Text(if (state.layer == MapLayer.RAIN) t("Radar: DWD via Bright Sky · Forecast: Open-Meteo · Map: OpenFreeMap, © OpenStreetMap")
                else t("Forecast: Open-Meteo · Map: OpenFreeMap, © OpenStreetMap"),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** Solid for radar, dashed for forecast hours, under the slider. */
@Composable
private fun RadarForecastBar(steps: List<MapStep>) {
    val radar = steps.count { it.isRadar }
    val color = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxWidth().height(4.dp).padding(horizontal = 10.dp).semantics {
        contentDescription = if (radar > 0) t("Radar first, then forecast") else t("Forecast")
    }) {
        val split = size.width * radar / (steps.size - 1).coerceAtLeast(1)
        if (radar > 0) drawLine(color, Offset(0f, size.height / 2), Offset(split.coerceAtMost(size.width), size.height / 2), strokeWidth = size.height)
        if (radar < steps.size) drawLine(color.copy(alpha = .6f), Offset(split, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = size.height,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
    }
}

@Composable
private fun Legend(layer: MapLayer, modifier: Modifier) {
    val (scale, from, to) = when (layer) {
        MapLayer.RAIN -> Triple(MapArt.rainScale(MaterialTheme.colorScheme.surface.luminance() < 0.5f), t("light"), t("heavy"))
        MapLayer.TEMPERATURE -> Triple(MapArt.TEMPERATURE, Fmt.temp(-12.0), Fmt.temp(34.0))
        MapLayer.WIND -> Triple(MapArt.WIND, t("calm"), Fmt.wind(MapArt.WIND.stops.last().first))
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(from, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(Modifier.weight(1f).padding(horizontal = 8.dp).height(8.dp)
            .background(Brush.horizontalGradient(scale.stops.map { Color(it.second or (0xFF shl 24)) }), RoundedCornerShape(4.dp)))
        Text(to, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
