package app.betterweather.compare

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.betterweather.compare.charts.HeatStrip
import app.betterweather.compare.charts.LineChart
import app.betterweather.compare.charts.RainScale
import app.betterweather.compare.charts.TimeAxis
import app.betterweather.compare.charts.YRange
import app.betterweather.core.data.providers.BrightSkyProvider
import app.betterweather.core.data.providers.MetNorwayProvider
import app.betterweather.core.data.providers.OpenMeteoProvider
import app.betterweather.core.model.Units
import app.betterweather.core.model.WindUnit
import app.betterweather.ui.theme.LocalDarkTheme
import app.betterweather.ui.theme.SourceColors
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@Composable
fun CompareRoute(landscape: Boolean, vm: CompareViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    CompareScreen(state, landscape, onRefresh = vm::refresh, onSpan = vm::setSpan, onSelect = vm::select)
}

@Composable
fun CompareScreen(
    state: CompareUiState,
    landscape: Boolean,
    onRefresh: () -> Unit,
    onSpan: (Span) -> Unit,
    onSelect: (String?) -> Unit,
) {
    val data = state.data
    Column(Modifier.fillMaxSize()) {
        Header(state, landscape, onRefresh, onSpan)
        when {
            data == null && state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            data == null -> ErrorState(state.error ?: "No forecast available", onRefresh)
            else -> Charts(state, data, landscape, onSpan, onSelect)
        }
    }
}

@Composable
private fun Header(state: CompareUiState, landscape: Boolean, onRefresh: () -> Unit, onSpan: (Span) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var credits by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(start = if (landscape) 8.dp else 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(state.location.name, style = if (landscape) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle(state), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (landscape) SpanToggle(state.span, onSpan, Modifier.width(260.dp).padding(end = 8.dp))
        IconButton(onClick = onRefresh, enabled = !state.loading) { Icon(Icons.Filled.Refresh, contentDescription = "Refresh") }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More options") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Data sources and credits") }, onClick = { menu = false; credits = true })
            }
        }
    }
    if (credits) CreditsDialog { credits = false }
}

private fun subtitle(state: CompareUiState): String {
    if (state.loading && state.updatedAt == null) return "Loading forecasts…"
    val time = state.updatedAt?.let {
        DateTimeFormatter.ofPattern("HH:mm").format(Instant.ofEpochSecond(it).atZone(state.zone))
    }
    val failed = if (state.failedSources.isNotEmpty()) " · ${state.failedSources.size} unavailable" else ""
    return listOfNotNull(time?.let { "Updated $it" }, "${state.sourceCount} sources$failed").joinToString(" · ")
}

@Composable
private fun SpanToggle(span: Span, onSpan: (Span) -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier) {
        listOf(Span.HOURS_48 to "48 hours", Span.DAYS_10 to "10 days").forEachIndexed { i, (s, label) ->
            SegmentedButton(selected = span == s, onClick = { onSpan(s) }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
        }
    }
}

@Composable
private fun Charts(state: CompareUiState, data: CompareData, landscape: Boolean, onSpan: (Span) -> Unit, onSelect: (String?) -> Unit) {
    val dark = LocalDarkTheme.current
    val color = { id: String -> SourceColors.color(id, dark) }
    val labels = data.sources.associate { it.sourceId to SourceColors.shortName(it.sourceId, it.label) }
    val name = { id: String -> labels[id] ?: id }
    val daily = state.span == Span.DAYS_10
    val axis = remember(data, state.zone) { TimeAxis(data.temperature.times, daily, state.zone) }
    val hp = if (landscape) 8.dp else 16.dp
    val tempFmt = { v: Double -> "${v.roundToInt()}°" }

    LazyColumn(contentPadding = PaddingValues(start = hp, end = hp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!landscape) item { SpanToggle(state.span, onSpan, Modifier.fillMaxWidth().padding(vertical = 4.dp)) }
        item { Legend(data, name, color, state.selected, onSelect) }
        item {
            ChartCard("Temperature", if (daily) "Highs, lows dashed · tap a line" else "°C · tap a line to highlight it") {
                LineChart(data.temperature, axis, color, state.selected, onSelect,
                    format = tempFmt, sourceName = name, height = if (landscape) 200.dp else 170.dp,
                    secondary = data.temperatureLow,
                    description = "Temperature for ${data.sources.size} sources", modifier = Modifier)
            }
        }
        item {
            ChartCard("Rain", if (daily) "Total per day, one row per source" else "Amount per hour, one row per source") {
                HeatStrip(data.rain, axis, name, state.selected, onSelect,
                    scale = if (daily) RainScale.DAILY else RainScale.HOURLY,
                    unit = if (daily) "mm/day" else "mm/h",
                    description = "Rain amount per source")
            }
        }
        if (!data.rainChance.isEmpty) item {
            val without = data.rainChance.series.filter { s -> s.values.all { it == null } }.map { name(it.sourceId) }
            ChartCard("Rain chance", if (without.isEmpty()) "%" else "% · ${without.joinToString(" and ")} ${if (without.size == 1) "gives" else "give"} none") {
                LineChart(data.rainChance, axis, color, state.selected, onSelect,
                    format = { "${it.roundToInt()}%" }, sourceName = name, height = 130.dp,
                    fixedRange = YRange(0.0, 100.0, 50.0), description = "Rain chance per source")
            }
        }
        item {
            ChartCard("Wind", if (daily) "Strongest per day, km/h" else "km/h") {
                LineChart(data.wind, axis, color, state.selected, onSelect,
                    format = { "${Units.wind(it, WindUnit.KILOMETRES_PER_HOUR).roundToInt()}" }, sourceName = name, height = 130.dp,
                    description = "Wind speed per source")
            }
        }
        item {
            ChartCard("Cloud cover", if (daily) "Average per day, %" else "%") {
                LineChart(data.cloud, axis, color, state.selected, onSelect,
                    format = { "${it.roundToInt()}%" }, sourceName = name, height = 130.dp,
                    fixedRange = YRange(0.0, 100.0, 50.0), description = "Cloud cover per source")
            }
        }
    }
}

@Composable
private fun Legend(data: CompareData, name: (String) -> String, color: (String) -> Color, selected: String?, onSelect: (String?) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(data.sources, key = { it.sourceId }) { s ->
            FilterChip(
                selected = selected == s.sourceId,
                onClick = { onSelect(s.sourceId) },
                label = { Text(name(s.sourceId)) },
                leadingIcon = { Box(Modifier.size(10.dp).background(color(s.sourceId), CircleShape)) },
            )
        }
    }
}

@Composable
private fun ChartCard(title: String, subtitle: String, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 240.dp))
            }
            Spacer(Modifier.size(4.dp))
            content()
        }
    }
}

@Composable
private fun ErrorState(message: String, onRetry: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Couldn't load the forecast", style = MaterialTheme.typography.titleMedium)
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
        Button(onClick = onRetry) { Text("Try again") }
    }
}

@Composable
private fun CreditsDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        title = { Text("Data sources") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Open-Meteo: weather data by Open-Meteo.com, licensed under CC BY 4.0. Models: ECMWF, NOAA GFS, DWD ICON, Météo-France, UK Met Office, Environment Canada GEM, JMA.")
                Text("MET Norway: weather data from the Norwegian Meteorological Institute (api.met.no), licensed under CC BY 4.0.")
                Text("Bright Sky: data from Deutscher Wetterdienst (DWD) via brightsky.dev, for places in and near Germany.")
                Text("BetterWeather shows no ads, uses no trackers and keeps your settings on this phone.")
            }
        },
    )
}

// Keep provider ids referenced so a renamed id breaks the build here, not silently in the colours.
@Suppress("unused") private val knownIds = listOf(OpenMeteoProvider.ID, MetNorwayProvider.ID, BrightSkyProvider.ID)
