package app.betterweather.compare

import app.betterweather.settings.t

import app.betterweather.settings.Fmt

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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import app.betterweather.core.consensus.ConsensusDay
import app.betterweather.core.consensus.Disagreement
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
fun CompareRoute(landscape: Boolean, vm: CompareViewModel = hiltViewModel(), onBack: () -> Unit = {}) {
    val state by vm.state.collectAsStateWithLifecycle()
    androidx.activity.compose.BackHandler(enabled = state.fromPlaces) { onBack() }
    CompareScreen(state, landscape, onRefresh = vm::refresh, onSpan = vm::setSpan, onSelect = vm::select,
        onDayAt = vm::openDayAt, onOpenDay = vm::openDay, onBack = onBack, onChangedDay = { d -> vm.showDay(state.location, d) })
}

@Composable
fun CompareScreen(
    state: CompareUiState,
    landscape: Boolean,
    onRefresh: () -> Unit,
    onSpan: (Span) -> Unit,
    onSelect: (String?) -> Unit,
    onDayAt: (Long) -> Unit = {},
    onOpenDay: (LocalDate?) -> Unit = {},
    onBack: () -> Unit = {},
    onChangedDay: (LocalDate) -> Unit = {},
) {
    val data = state.data
    Column(Modifier.fillMaxSize()) {
        Header(state, landscape, onRefresh, onSpan, onBack)
        when {
            data == null && state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            data == null -> ErrorState(state.error ?: t("No forecast available"), onRefresh)
            else -> Charts(state, data, landscape, onSpan, onSelect, onDayAt, onOpenDay, onChangedDay)
        }
    }
    if (state.openDay != null && state.days.isNotEmpty()) DaySheet(state, onOpenDay, onSelect)
}

@Composable
private fun Header(state: CompareUiState, landscape: Boolean, onRefresh: () -> Unit, onSpan: (Span) -> Unit, onBack: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var credits by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(start = if (landscape) 8.dp else 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.fromPlaces) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t("Back")) }
        Column(Modifier.weight(1f)) {
            Text(state.location.name, style = if (landscape) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            app.betterweather.ui.WrapFitText(subtitle(state), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (landscape) SpanToggle(state, onSpan, Modifier.width(if (state.day != null) 340.dp else 260.dp).padding(end = 8.dp))
        IconButton(onClick = onRefresh, enabled = !state.loading) { Icon(Icons.Filled.Refresh, contentDescription = t("Refresh")) }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = t("More options")) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(t("Data sources and credits")) }, onClick = { menu = false; credits = true })
            }
        }
    }
    if (credits) CreditsDialog { credits = false }
}

private fun subtitle(state: CompareUiState): String {
    if (state.loading && state.updatedAt == null) return t("Loading forecasts…")
    val time = state.updatedAt?.let {
        Fmt.time(it, state.zone)
    }
    val failed = if (state.failedSources.isNotEmpty()) " · " + t("%s unavailable", state.failedSources.size) else ""
    return listOfNotNull(time?.let { t("Updated %s", it) }, t("%s sources", state.sourceCount) + failed).joinToString(" · ")
}

@Composable
private fun SpanToggle(state: CompareUiState, onSpan: (Span) -> Unit, modifier: Modifier = Modifier) {
    // A day opened from Places gets its own segment, e.g. "Fri 18".
    val options = listOf(Span.HOURS_48 to t("48 hours"), Span.DAYS_10 to t("10 days")) +
        listOfNotNull(state.day?.let { Span.DAY to DateTimeFormatter.ofPattern("EEE d", app.betterweather.settings.Fmt.locale).format(it) })
    // One size for all segments: about a third of the width each, less the button's own padding.
    val size = app.betterweather.ui.rememberFitSize(options.map { it.second }, MaterialTheme.typography.labelLarge,
        (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp - 32.dp) / options.size - 32.dp)
    SingleChoiceSegmentedButtonRow(modifier) {
        options.forEachIndexed { i, (s, label) ->
            SegmentedButton(selected = state.span == s, onClick = { onSpan(s) }, shape = SegmentedButtonDefaults.itemShape(i, options.size)) {
                app.betterweather.ui.FitText(label, style = androidx.compose.material3.LocalTextStyle.current.copy(fontSize = size), minSize = size)
            }
        }
    }
}

@Composable
private fun Charts(
    state: CompareUiState, data: CompareData, landscape: Boolean, onSpan: (Span) -> Unit, onSelect: (String?) -> Unit,
    onDayAt: (Long) -> Unit, onOpenDay: (LocalDate?) -> Unit, onChangedDay: (LocalDate) -> Unit = {},
) {
    val dark = LocalDarkTheme.current
    val color = { id: String -> SourceColors.color(id, dark) }
    val labels = data.sources.associate { it.sourceId to SourceColors.shortName(it.sourceId, it.label) }
    val name = { id: String -> labels[id] ?: id }
    val daily = state.span == Span.DAYS_10
    val axis = remember(data, state.zone) { TimeAxis(data.temperature.times, daily, state.zone, where = state.location) }
    val hp = if (landscape) 8.dp else 16.dp
    val tempFmt = { v: Double -> Fmt.temp(v) }
    var allRain by remember { mutableStateOf(false) }
    val consensusNote = { chart: ChartData -> if (chart.sourceCount >= 5) t("bold: median · shaded: middle 80%") else t("bold: median · shaded: range") }

    LazyColumn(contentPadding = PaddingValues(start = hp, end = hp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!landscape) item { SpanToggle(state, onSpan, Modifier.fillMaxWidth().padding(vertical = 4.dp)) }
        item { Legend(data, name, color, state.selected, onSelect) }
        if (state.span != Span.DAY) state.flags.firstOrNull()?.let { flag ->
            item { FlagBanner(flag, state.flags.drop(1), state.days.firstOrNull { it.date == flag.date }, name) { onOpenDay(flag.date) } }
        }
        // A day (from Today, Places or a change note): what changed since yesterday, with yesterday's forecast dashed.
        val changes = state.changes
        if (state.span == Span.DAY && state.day != null && changes != null) item {
            app.betterweather.changes.ChangesCard(changes, state.day, onChangedDay)
        }
        if (state.span != Span.DAY && state.farOff.isNotEmpty()) item { FarOffNote(state.farOff, name, onOpenDay) }
        item {
            ChartCard(t("Temperature"), if (daily) t("Lows dashed · bold: median · shaded: spread") else "${if (Fmt.temp(0.0) == "0°") "°C" else "°F"} · ${consensusNote(data.temperature)}") {
                LineChart(data.temperature, axis, color, state.selected, onSelect,
                    format = tempFmt, sourceName = name, height = if (landscape) 200.dp else 170.dp,
                    secondary = data.temperatureLow, showConsensus = true, onDay = onDayAt,
                    description = t("Temperature for %s sources with median and range", data.sources.size), modifier = Modifier)
            }
        }
        item {
            ChartCard(t("Rain"), when {
                allRain -> if (daily) t("Total per day: median, then each source") else t("Per hour: median, then each source")
                daily -> t("Median total per day")
                else -> t("Median amount per hour")
            }) {
                HeatStrip(data.rain, axis, name, state.selected, onSelect,
                    scale = if (daily) RainScale.DAILY else RainScale.HOURLY,
                    unit = if (daily) t(if (Fmt.inches) "in/day" else "mm/day") else "${Fmt.rainUnit}/h",
                    description = if (allRain) t("Rain amount, median and per source") else t("Median rain amount"),
                    showMedian = true, showSources = allRain, onDay = onDayAt)
                TextButton(onClick = { allRain = !allRain }, contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Text(if (allRain) t("Hide sources") else t("Show all %s sources", data.rain.sourceCount))
                    Icon(if (allRain) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }
        if (!data.rainChance.isEmpty) item {
            val without = data.rainChance.series.filter { s -> s.values.all { it == null } }.map { name(it.sourceId) }
            ChartCard(t("Rain chance"), if (without.isEmpty()) "%" else "% · " + t(if (without.size == 1) "%s gives none" else "%s give none", without.joinToString(t(" and ")))) {
                LineChart(data.rainChance, axis, color, state.selected, onSelect,
                    format = { "${it.roundToInt()}%" }, sourceName = name, height = 130.dp,
                    fixedRange = YRange(0.0, 100.0, 50.0), showConsensus = true, onDay = onDayAt,
                    description = t("Rain chance per source with median and range"))
            }
        }
        item {
            ChartCard(t("Wind"), if (daily) t("Strongest per day, %s", Fmt.windUnit) else Fmt.windUnit) {
                LineChart(data.wind, axis, color, state.selected, onSelect,
                    format = { "${Fmt.windValue(it)}" }, sourceName = name, height = 130.dp,
                    showConsensus = true, onDay = onDayAt, description = t("Wind speed per source with median and range"))
            }
        }
        item {
            ChartCard(t("Cloud cover"), if (daily) t("Average per day, %s", "%") else "%") {
                LineChart(data.cloud, axis, color, state.selected, onSelect,
                    format = { "${it.roundToInt()}%" }, sourceName = name, height = 130.dp,
                    fixedRange = YRange(0.0, 100.0, 50.0), showConsensus = true, onDay = onDayAt,
                    description = t("Cloud cover per source with median and range"))
            }
        }
    }
}

private val AmberLight = Color(0xFFFFF1D6) to Color(0xFF6B4500)
private val AmberDark = Color(0xFF3A2A0C) to Color(0xFFFFD58A)

/** A quiet line for days where one or two sources are far off but the rest agree; a tap opens that day's table. */
@Composable
internal fun FarOffNote(days: List<app.betterweather.core.consensus.FarOffDay>, name: (String) -> String, onOpenDay: (LocalDate?) -> Unit) {
    val (_, amberInk) = if (LocalDarkTheme.current) AmberDark else AmberLight
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 3.dp)) {
            days.take(2).forEach { d ->
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = t("Open the day's source table")) { onOpenDay(d.date) }
                    .padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.Top) {
                    Box(Modifier.padding(top = 5.dp).size(8.dp).background(if (LocalDarkTheme.current) amberInk.copy(alpha = .8f) else Color(0xFFE0A030), CircleShape))
                    Spacer(Modifier.width(9.dp))
                    Text(FlagText.farOff(d, name) + if (d === days.take(2).last() && days.size > 2) t(" and %s more", days.size - 2) else "",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** Amber note above the charts when sources clearly disagree; a tap opens that day's table. */
@Composable
internal fun FlagBanner(flag: Disagreement, more: List<Disagreement>, day: ConsensusDay?, name: (String) -> String, onOpen: () -> Unit) {
    val (bg, ink) = if (LocalDarkTheme.current) AmberDark else AmberLight
    val detail = day?.let { FlagText.detail(flag, it, name) }.orEmpty()
    Surface(
        color = bg, contentColor = ink, shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = t("Open the day's source table"), onClick = onOpen),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Text(FlagText.title(flag), style = MaterialTheme.typography.titleSmall)
            Text(listOf(detail, t("Tap for the day's table.")).filter { it.isNotEmpty() }.joinToString(" "),
                style = MaterialTheme.typography.bodySmall)
            if (more.isNotEmpty()) Text(t("Also: %s", more.take(2).joinToString("; ") { FlagText.short(it) }) +
                if (more.size > 2) t(" and %s more", more.size - 2) else "",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 3.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DaySheet(state: CompareUiState, onOpenDay: (LocalDate?) -> Unit, onSelect: (String?) -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = { onOpenDay(null) }, sheetState = sheet) {
        DayTable(state, onOpenDay, onSelect, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 24.dp))
    }
}

/** The per-day source table: each source's high, low, rain and wind, and the consensus. */
@Composable
internal fun DayTable(state: CompareUiState, onOpenDay: (LocalDate?) -> Unit, onSelect: (String?) -> Unit, modifier: Modifier = Modifier) {
    val date = state.openDay ?: state.days.firstOrNull()?.date ?: return
    val day = state.days.firstOrNull { it.date == date } ?: return
    val dark = LocalDarkTheme.current
    val (amberBg, amberInk) = if (dark) AmberDark else AmberLight
    // Values far from the rest, in any column; ▲/▼ shows which way when that is switched on in Settings.
    val outliers = remember(day) { FlagText.outliers(day) }
    val arrows = app.betterweather.settings.AppSettings.state.collectAsState().value.outlierArrows
    val name = { id: String -> SourceColors.shortName(id, day.sources.firstOrNull { it.sourceId == id }?.label ?: id) }
    val kmh = { ms: Double? -> ms?.let { "${Fmt.windValue(it)}" } ?: "–" }
    val deg = { c: Double? -> Fmt.temp(c) }
    val mm = { v: Double? -> v?.let { Fmt.rainValue(it) } ?: "–" }
    val sources = day.sources.sortedWith(compareBy({ SourceColors.order(it.sourceId) }, { it.label }))

    Column(modifier) {
        Text(date.format(DateTimeFormatter.ofPattern("EEEE d MMMM", app.betterweather.settings.Fmt.locale)), style = MaterialTheme.typography.headlineSmall)
        Text(t("Tap another day to switch"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            items(state.days, key = { it.date.toString() }) { d ->
                FilterChip(selected = d.date == date, onClick = { onOpenDay(d.date) },
                    label = { Text("${d.date.dayOfWeek.getDisplayName(TextStyle.SHORT, app.betterweather.settings.Fmt.locale)} ${d.date.dayOfMonth}") })
            }
        }
        // Headers share one size, and so do the names in the first column, so no row looks smaller than its neighbours.
        val heads = listOf(t("High"), t("Low"), t("Rain") + " " + Fmt.rainUnit, t("Wind") + " " + Fmt.windUnit)
        val tableW = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp - 32.dp
        val cellW = tableW / 5.7f - 6.dp
        val headSize = app.betterweather.ui.rememberFitSize(heads + t("Source"), MaterialTheme.typography.labelSmall, cellW, maxLines = 2)
        val nameStyle = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
        val nameSize = app.betterweather.ui.rememberFitSize(sources.map { name(it.sourceId) }, nameStyle, cellW * 1.7f - 16.dp)
        val consensusSize = app.betterweather.ui.rememberFitSize(listOf(t("Consensus")), nameStyle, cellW * 1.7f)
        @Composable
        fun Cells(first: @Composable () -> Unit, cells: List<String>, bold: Boolean = false, header: Boolean = false, highlight: Map<Int, Boolean> = emptyMap()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                Box(Modifier.weight(1.7f)) { first() }
                cells.forEachIndexed { i, c ->
                    val style = if (header) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodyMedium
                    val hl = i in highlight
                    val shown = if (hl && arrows) (if (highlight[i] == true) "▲\u2009" else "▼\u2009") + c else c
                    // "Viento km/h" puts the unit on a second line rather than being cut off.
                    if (header) app.betterweather.ui.WrapFitText(c, style = style.copy(fontSize = headSize), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End, modifier = Modifier.weight(1f).padding(start = 4.dp), minSize = headSize)
                    else Text(shown, style = style, textAlign = TextAlign.End, maxLines = 1, softWrap = false,
                        fontWeight = if (bold || hl) FontWeight.Bold else null,
                        color = when { hl -> amberInk; header -> MaterialTheme.colorScheme.onSurfaceVariant; else -> Color.Unspecified },
                        modifier = Modifier.weight(1f).padding(start = 4.dp)
                            .then(if (hl) Modifier.background(amberBg, RoundedCornerShape(4.dp)).padding(horizontal = 4.dp) else Modifier))
                }
            }
        }
        Cells({ app.betterweather.ui.FitText(t("Source"), style = MaterialTheme.typography.labelSmall.copy(fontSize = headSize),
            color = MaterialTheme.colorScheme.onSurfaceVariant, minSize = headSize) }, heads, header = true)
        HorizontalDivider()
        sources.forEach { s ->
            val focus = state.selected == s.sourceId
            Box(Modifier.clickable(role = Role.Button, onClickLabel = t("Highlight %s in the charts", name(s.sourceId))) { onSelect(s.sourceId) }) {
                Cells({
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(9.dp).background(SourceColors.color(s.sourceId, dark), CircleShape))
                        Spacer(Modifier.width(6.dp))
                        app.betterweather.ui.FitText(name(s.sourceId), style = MaterialTheme.typography.bodyMedium.copy(fontSize = nameSize,
                            fontWeight = if (focus) FontWeight.Bold else null), minSize = nameSize)
                    }
                }, listOf(deg(s.highC), deg(s.lowC), mm(s.rainMm), kmh(s.maxWindMs)), bold = focus,
                    highlight = outliers[s.sourceId].orEmpty())
            }
        }
        HorizontalDivider(thickness = 1.5.dp, color = MaterialTheme.colorScheme.onSurface)
        Cells({ app.betterweather.ui.FitText(t("Consensus"), style = nameStyle.copy(fontSize = minOf(nameSize.value, consensusSize.value).sp), minSize = app.betterweather.ui.MIN_TEXT) },
            listOf(deg(day.high?.median), deg(day.low?.median), mm(day.rain?.median), kmh(day.maxWind?.median)), bold = true)
        if (outliers.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            Box(Modifier.size(width = 16.dp, height = 12.dp).background(amberBg, RoundedCornerShape(3.dp)))
            Spacer(Modifier.width(7.dp))
            Text(if (arrows) t("Marked: far from the other sources (▲ more, ▼ less)") else t("Marked: far from the other sources"),
                style = MaterialTheme.typography.bodySmall)
        }
        Text(t("Consensus is the median of the sources. Highs, lows and wind are each source's own extremes for the day."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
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
            // Title and key share a line while both fit; a long key moves under the title instead of being cut off.
            androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                app.betterweather.ui.FitText(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(end = 8.dp))
                app.betterweather.ui.WrapFitText(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Bottom))
            }
            Spacer(Modifier.size(4.dp))
            content()
        }
    }
}

@Composable
private fun ErrorState(message: String, onRetry: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(t("Couldn't load the forecast"), style = MaterialTheme.typography.titleMedium)
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
        Button(onClick = onRetry) { Text(t("Try again")) }
    }
}

@Composable
private fun CreditsDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(t("Close")) } },
        title = { Text(t("Data sources")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t("Open-Meteo: weather data by Open-Meteo.com, licensed under CC BY 4.0. Models: ECMWF, NOAA GFS, DWD ICON, Météo-France, UK Met Office, Environment Canada GEM, JMA."))
                Text(t("MET Norway: weather data from the Norwegian Meteorological Institute (api.met.no), licensed under CC BY 4.0."))
                Text(t("Bright Sky: data from Deutscher Wetterdienst (DWD) via brightsky.dev, from the nearest DWD weather station."))
                Text(t("BetterWeather shows no ads, uses no trackers and keeps your settings on this phone."))
            }
        },
    )
}

// Keep provider ids referenced so a renamed id breaks the build here, not silently in the colours.
@Suppress("unused") private val knownIds = listOf(OpenMeteoProvider.ID, MetNorwayProvider.ID, BrightSkyProvider.ID)
