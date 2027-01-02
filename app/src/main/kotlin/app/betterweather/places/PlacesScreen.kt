package app.betterweather.places

import app.betterweather.settings.t

import app.betterweather.settings.Fmt

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.betterweather.R
import app.betterweather.core.data.places.PlaceResult
import app.betterweather.core.model.Location
import app.betterweather.widget.WidgetArt
import app.betterweather.widget.WidgetForecast
import kotlin.math.roundToInt

@Composable
fun PlacesRoute(
    onOpenDay: (Location, java.time.LocalDate) -> Unit = { _, _ -> },
    onOpenMap: (Location) -> Unit = {},
    vm: PlacesViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    // Back ends editing or a search first, and only then leaves the tab.
    androidx.activity.compose.BackHandler(state.editing || state.query.isNotEmpty()) { vm.setEditing(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.locationAnswered(it) }
    PlacesScreen(
        state,
        PlacesActions(
            onQuery = vm::setQuery, onAdd = vm::add, onEdit = vm::setEditing, onRemove = vm::remove,
            onMakeYourPlace = vm::makeYourPlace, onMove = vm::move,
            onAllow = { ask.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }, onNotNow = vm::notNow,
            onOpenDay = onOpenDay, onOpenMap = onOpenMap,
            onFind = { vm.find() },
            onTurnOn = {
                // Switched on meanwhile (quick settings): just look again.
                if (Locator.on(context)) vm.find()
                else runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
            },
        ),
    )
}

class PlacesActions(
    val onQuery: (String) -> Unit = {},
    val onAdd: (PlaceResult) -> Unit = {},
    val onEdit: (Boolean) -> Unit = {},
    val onRemove: (Location) -> Unit = {},
    val onMakeYourPlace: (Location) -> Unit = {},
    val onMove: (Int, Int) -> Unit = { _, _ -> },
    val onAllow: () -> Unit = {},
    val onNotNow: () -> Unit = {},
    val onOpenDay: (Location, java.time.LocalDate) -> Unit = { _, _ -> },
    val onOpenMap: (Location) -> Unit = {},
    /** Look for where you are again. */
    val onFind: () -> Unit = {},
    /** Location is off: open the phone's switch for it. */
    val onTurnOn: () -> Unit = {},
)

@Composable
fun PlacesScreen(state: PlacesUiState, actions: PlacesActions, initiallyOpen: String? = null) {
    // One row open at a time, by the place's cache key.
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(initiallyOpen) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (state.editing) t("Edit places") else t("Places"), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            if (state.editing) TextButton(onClick = { actions.onEdit(false) }) { Text(t("Done")) }
            else if (state.query.isEmpty()) TextButton(onClick = { actions.onEdit(true) }) { Text(t("Edit")) }
        }
        when {
            state.editing -> EditList(state, actions)
            else -> {
                SearchBar(state.query, actions.onQuery)
                if (state.query.isNotBlank()) Results(state, actions)
                else PlaceList(state, actions, open) { key -> open = if (open == key) null else key }
            }
        }
    }
}

@Composable
private fun SearchBar(query: String, onQuery: (String) -> Unit) {
    TextField(
        value = query, onValueChange = onQuery, singleLine = true,
        placeholder = { Text(t("Search for a place")) },
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Filled.Close, t("Clear search")) } },
        shape = RoundedCornerShape(28.dp),
        colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
    )
}

@Composable
private fun Results(state: PlacesUiState, actions: PlacesActions) {
    LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp)) {
        if (state.searching && state.results.isEmpty()) item {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp)) }
        }
        if (!state.searching && state.results.isEmpty() && state.query.trim().length >= 2) item {
            Text(t("No places found"), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp))
        }
        items(state.results, key = { it.location.cacheKey + it.detail }) { r ->
            val saved = state.saved(r.location)
            Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Icon(Icons.Filled.Place, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(Modifier.weight(1f)) {
                    Text(r.location.name, style = MaterialTheme.typography.bodyLarge)
                    if (r.detail.isNotEmpty()) Text(r.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (saved) Text(t("Saved"), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                else IconButton(onClick = { actions.onAdd(r) }) { Icon(Icons.Filled.Add, t("Save %s", r.location.name), tint = MaterialTheme.colorScheme.primary) }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        }
    }
}

@Composable
private fun PlaceList(state: PlacesUiState, actions: PlacesActions, open: String?, onToggle: (String) -> Unit) {
    @Composable
    fun Entry(p: PlaceRow, followsYou: Boolean, yourPlace: Boolean) {
        val key = (if (followsYou) "here:" else "") + p.location.cacheKey
        val isOpen = open == key && p.forecast != null
        if (isOpen) {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                Column {
                    PlaceLine(p.location.name, p.forecast, followsYou, yourPlace, onClick = { onToggle(key) }, inset = 8.dp)
                    OpenDays(p, actions)
                }
            }
        } else PlaceLine(p.location.name, p.forecast, followsYou, yourPlace, onClick = { if (p.forecast != null) onToggle(key) })
    }
    LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp)) {
        if (state.locationAllowed) item {
            val here = state.here
            if (here != null) Entry(here, followsYou = true, yourPlace = false)
            else PlaceLine(t("Where I am"), null, followsYou = true, yourPlace = false, detail = when (state.hereProblem) {
                null -> t("Finding you…")
                HereProblem.OFF -> t("Location is off on the phone")
                HereProblem.NOT_FOUND -> t("No position found")
            }, button = when (state.hereProblem) {
                null -> null
                HereProblem.OFF -> t("Turn on") to actions.onTurnOn
                HereProblem.NOT_FOUND -> t("Retry") to actions.onFind
            })
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        } else if (!state.askedForLocation) item { AllowCard(actions) }
        items(state.favourites.size, key = { state.favourites[it].location.cacheKey }) { i ->
            val p = state.favourites[i]
            if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            Entry(p, followsYou = false, yourPlace = i == 0)
        }
    }
}

/** The opened row: 5 days (tap one for Compare on that day), then a thin line with the hint and Map. */
@Composable
private fun OpenDays(p: PlaceRow, actions: PlacesActions) {
    val f = p.forecast ?: return
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), horizontalArrangement = Arrangement.SpaceAround) {
        f.days.take(5).forEach { d ->
            Column(
                Modifier.clip(RoundedCornerShape(12.dp)).clickable { actions.onOpenDay(p.location, d.date) }.padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(d.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, app.betterweather.settings.Fmt.locale),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Image(painterResource(WidgetArt.icon(d.condition, false)), WidgetArt.describe(d.condition), Modifier.size(26.dp))
                Text(Fmt.temp(d.highC), style = MaterialTheme.typography.bodyMedium)
                Text(Fmt.temp(d.lowC), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(t("Tap a day for Compare"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        TextButton(onClick = { actions.onOpenMap(p.location) }, contentPadding = PaddingValues(horizontal = 12.dp)) {
            Icon(MapIcon, null, Modifier.size(16.dp))
            Spacer(Modifier.size(6.dp))
            Text(t("Map") + " ›", style = MaterialTheme.typography.labelLarge)
        }
    }
}

private val MapIcon: androidx.compose.ui.graphics.vector.ImageVector =
    androidx.compose.ui.graphics.vector.ImageVector.Builder("Map", 24.dp, 24.dp, 24f, 24f).apply {
        path(
            stroke = androidx.compose.ui.graphics.SolidColor(Color.Black), strokeLineWidth = 2f,
            strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round, strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round,
        ) {
            moveTo(9f, 4f); lineTo(3f, 6f); lineTo(3f, 20f); lineTo(9f, 18f); lineTo(15f, 20f); lineTo(21f, 18f); lineTo(21f, 4f); lineTo(15f, 6f); close()
            moveTo(9f, 4f); lineTo(9f, 18f); moveTo(15f, 6f); lineTo(15f, 20f)
        }
    }.build()

/** One compact row: name, when rain comes and how many sources agree; then the temperature and the sky. */
@Composable
private fun PlaceLine(
    name: String, f: WidgetForecast?, followsYou: Boolean, yourPlace: Boolean, detail: String? = null,
    onClick: (() -> Unit)? = null, inset: androidx.compose.ui.unit.Dp = 16.dp,
    button: Pair<String, () -> Unit>? = null,
) {
    Row(Modifier.fillMaxWidth().height(64.dp).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(horizontal = inset), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (followsYou) Icon(painterResource(R.drawable.ic_here), t("Where you are"), Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
                Text(name, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (yourPlace) Icon(Icons.Filled.Home, t("Your place"), Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // Shorter forms when the full line doesn't fit: "Rain 02:00 · 8/9 agree", then "☂ 02:00 · 8/9".
            val lines = detail?.let { listOf(it) } ?: f?.let { w ->
                val rain = app.betterweather.widget.rainOptions(w)
                rain.map { "$it · ${t("%s/%s agree", w.agreeNow, w.sourceCount)}" } + rain.drop(1).map { "$it · ${w.agreeNow}/${w.sourceCount}" }
            } ?: listOf(t("Loading…"))
            app.betterweather.ui.FitText(lines, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (f != null) {
            Text(Fmt.temp(f.tempNow), fontSize = 28.sp, fontWeight = FontWeight.Light)
            Image(painterResource(WidgetArt.icon(f.conditionNow, f.nightNow)), WidgetArt.describe(f.conditionNow), Modifier.size(32.dp))
        }
        button?.let { (label, tap) ->
            androidx.compose.material3.OutlinedButton(onClick = tap, contentPadding = PaddingValues(horizontal = 14.dp)) { Text(label, maxLines = 1) }
        }
    }
}

@Composable
private fun AllowCard(actions: PlacesActions) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(painterResource(R.drawable.ic_here), null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Text(t("Weather where you are"), style = MaterialTheme.typography.titleMedium)
            }
            Text(t("Allow approximate location (about 1 km) to see it here and in widgets. It stays on your phone; only rounded coordinates go to the weather services."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp, bottom = 12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = actions.onAllow) { Text(t("Allow")) }
                TextButton(onClick = actions.onNotNow) { Text(t("Not now")) }
            }
        }
    }
}

/** Edit mode: ★ makes a place your place (moves it first), ≡ drags to reorder, the bin removes. */
@Composable
private fun EditList(state: PlacesUiState, actions: PlacesActions) {
    val rowPx = with(LocalDensity.current) { EDIT_ROW.toPx() }
    var dragged by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val current by rememberUpdatedState(state.favourites)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
        state.favourites.forEachIndexed { i, p ->
            val key = p.location.cacheKey
            val isDragged = dragged == key
            if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            Row(
                Modifier.fillMaxWidth().height(EDIT_ROW)
                    .then(if (isDragged) Modifier.offset { androidx.compose.ui.unit.IntOffset(0, offset.roundToInt()) }
                        .graphicsLayer { shadowElevation = 12f }.background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp)) else Modifier)
                    .padding(start = 4.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { actions.onRemove(p.location) }, enabled = state.favourites.size > 1) {
                    Icon(Icons.Filled.Delete, t("Remove %s", p.location.name),
                        tint = if (state.favourites.size > 1) Color(0xFFE5484D) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
                }
                Column(Modifier.weight(1f)) {
                    // The row has a fixed height (dragging counts in rows), so the name keeps one line and the hint at most two.
                    app.betterweather.ui.FitText(p.location.name, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp))
                    app.betterweather.ui.WrapFitText(if (i == 0) t("Your place") else t("Tap ★ to make it your place"), style = MaterialTheme.typography.bodySmall,
                        color = if (i == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { actions.onMakeYourPlace(p.location) }) {
                    Icon(Icons.Filled.Star, if (i == 0) t("Your place") else t("Make %s your place", p.location.name),
                        tint = if (i == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
                }
                Icon(Icons.Filled.Menu, t("Drag to reorder"), tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(48.dp).padding(12.dp).pointerInput(key) {
                        detectDragGestures(
                            onDragStart = { dragged = key; offset = 0f },
                            onDragEnd = { dragged = null; offset = 0f },
                            onDragCancel = { dragged = null; offset = 0f },
                        ) { change, amount ->
                            change.consume()
                            offset += amount.y
                            val from = current.indexOfFirst { it.location.cacheKey == key }
                            val steps = (offset / rowPx).roundToInt()
                            val to = (from + steps).coerceIn(0, current.lastIndex)
                            if (from >= 0 && to != from) {
                                actions.onMove(from, to)
                                offset -= (to - from) * rowPx
                            }
                        }
                    })
            }
        }
        Text(t("The first place is your place: the app and new widgets show it. Drag ≡ to change the order, which widget menus and the places strip follow."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
        Spacer(Modifier.height(16.dp))
    }
}

/** Height of one row while editing: room for the name and a two-line hint at large text sizes. */
private val EDIT_ROW = 72.dp
