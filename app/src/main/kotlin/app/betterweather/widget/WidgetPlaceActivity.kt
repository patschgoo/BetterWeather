package app.betterweather.widget

import app.betterweather.settings.t

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import app.betterweather.R
import app.betterweather.places.Locator
import app.betterweather.places.Places
import app.betterweather.places.WidgetPlace
import app.betterweather.ui.theme.BetterWeatherTheme
import kotlinx.coroutines.launch

/** The menu that opens when you tap a widget's place name: where I am, or one of your places. */
class WidgetPlaceActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appWidgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        val glanceId = runCatching { GlanceAppWidgetManager(this).getGlanceIdBy(appWidgetId) }.getOrNull() ?: run { finish(); return }

        setContent {
            BetterWeatherTheme {
                val scope = rememberCoroutineScope()
                var current by remember { mutableStateOf<String?>(null) }
                androidx.compose.runtime.LaunchedEffect(Unit) {
                    val prefs = getAppWidgetState<Preferences>(this@WidgetPlaceActivity, PreferencesGlanceStateDefinition, glanceId)
                    current = WidgetPlace.of(this@WidgetPlaceActivity, prefs[WidgetData.PLACE]).key
                }
                fun save(key: String) = scope.launch {
                    updateAppWidgetState(this@WidgetPlaceActivity, glanceId) { it[WidgetData.PLACE] = key }
                    WidgetRefresh.updateAll(this@WidgetPlaceActivity)
                    finish()
                }
                // Tapping outside the menu closes it.
                Box(
                    Modifier.fillMaxSize().background(Color(0x66000000))
                        .clickable(remember { MutableInteractionSource() }, indication = null) { finish() },
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        Modifier.widthIn(max = 360.dp).padding(24.dp).clickable(remember { MutableInteractionSource() }, indication = null) {},
                        shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 6.dp,
                    ) {
                        Column(Modifier.padding(vertical = 12.dp)) {
                            Text(t("Show in this widget"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                            PlaceChoices(current, menu = true) { save(it) }
                        }
                    }
                }
            }
        }
    }

    companion object {
        /** One intent per widget (the data URI keeps the widgets' tap targets apart). */
        fun intent(context: Context, appWidgetId: Int): Intent = Intent(context, WidgetPlaceActivity::class.java)
            .setData(Uri.parse("betterweather://widget/$appWidgetId/place"))
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
}

/**
 * Asks for approximate location when needed, finds where the person is and calls [onDone] with
 * true, or false when location stays off.
 */
@Composable
fun rememberFindMe(onDone: (Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) scope.launch { Locator.update(context, force = true); onDone(true) } else onDone(false)
    }
    return {
        if (Locator.allowed(context)) scope.launch { Locator.update(context); onDone(true) }
        else launcher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
    }
}

/** "Where I am · Garching", then your places, the first marked as your place. Picks a key ("gps" or a favourite's). */
@Composable
fun PlaceChoices(selected: String?, menu: Boolean, onPick: (String) -> Unit) {
    val context = LocalContext.current
    var here by remember { mutableStateOf(Places.here(context)) }
    var finding by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    val favourites = remember { Places.favourites(context) }
    // Opening the menu refreshes the fix (at most hourly), so the town shown is current.
    androidx.compose.runtime.LaunchedEffect(Unit) { if (Locator.allowed(context)) here = Locator.update(context) }
    val findMe = rememberFindMe { ok ->
        finding = false
        here = Places.here(context)
        if (ok) onPick(WidgetPlace.GPS) else denied = true
    }
    Column {
        PlaceRow(
            title = t("Where I am") + (here?.let { " · ${it.location.name}" } ?: ""),
            detail = when {
                finding -> t("Finding you…")
                denied -> t("Location is off for BetterWeather. Turn on approximate location in the app's settings.")
                menu -> null
                else -> t("Uses your rough location (about 1 km), updated when you open the app or this menu.")
            },
            icon = { Icon(painterResource(R.drawable.ic_here), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurface) },
            selected = selected == WidgetPlace.GPS, menu = menu,
        ) { finding = true; denied = false; findMe() }
        favourites.forEachIndexed { i, place ->
            PlaceRow(
                title = place.name + if (i == 0 && menu) " " + t("(your place)") else "",
                detail = if (i == 0 && !menu) t("Your set place") else null,
                icon = { if (i == 0) Icon(Icons.Filled.Home, null, Modifier.size(18.dp)) else Spacer(Modifier.size(18.dp)) },
                selected = selected == Places.key(place), menu = menu,
            ) { onPick(Places.key(place)) }
        }
    }
}

@Composable
private fun PlaceRow(title: String, detail: String?, icon: @Composable () -> Unit, selected: Boolean, menu: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .then(if (menu && selected) Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)) else Modifier)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = if (menu) 20.dp else 0.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!menu) RadioButton(selected = selected, onClick = null)
        icon()
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * For the several-places widget: where I am always first, then up to [max] places in all.
 * [selected] is the ordered key list.
 */
@Composable
fun PlaceTicks(selected: List<String>, max: Int, onChange: (List<String>) -> Unit) {
    val context = LocalContext.current
    var here by remember { mutableStateOf(Places.here(context)) }
    var denied by remember { mutableStateOf(false) }
    val favourites = remember { Places.favourites(context) }
    fun toggle(key: String, on: Boolean) {
        val keys = if (on) selected + key else selected - key
        // Keep where I am first and the places in the order of your Places list.
        val order = listOf(WidgetPlace.GPS) + favourites.map(Places::key)
        onChange(order.filter { it in keys }.take(max))
    }
    val findMe = rememberFindMe { ok -> here = Places.here(context); if (ok) toggle(WidgetPlace.GPS, true) else denied = true }
    Column {
        TickRow(t("Where I am"), if (denied) t("Location is off for BetterWeather.") else t("Always first") + (here?.let { " · ${it.location.name}" } ?: ""),
            WidgetPlace.GPS in selected, enabled = true) { on -> if (on) { denied = false; findMe() } else toggle(WidgetPlace.GPS, false) }
        favourites.forEachIndexed { i, place ->
            val key = Places.key(place)
            val on = key in selected
            TickRow(place.name, if (i == 0) t("Your set place") else null, on, enabled = on || selected.size < max) { toggle(key, it) }
        }
        if (favourites.size < 3) Text(
            t("Add more places on the Places screen."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun TickRow(title: String, detail: String?, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Checkbox) { onChange(!checked) }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Column(Modifier.padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
