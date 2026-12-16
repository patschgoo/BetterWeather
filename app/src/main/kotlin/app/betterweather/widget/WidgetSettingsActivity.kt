package app.betterweather.widget

import app.betterweather.settings.t

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.datastore.preferences.core.Preferences
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import app.betterweather.places.WidgetPlace
import app.betterweather.ui.theme.BetterWeatherTheme
import kotlinx.coroutines.launch

/** Opens when a widget is placed, and again from the launcher's widget settings. */
class WidgetSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appWidgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        // Placing the widget without choosing keeps the default (Glass).
        setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        val glanceId = GlanceAppWidgetManager(this).getGlanceIdBy(appWidgetId)
        val kind = AppWidgetManager.getInstance(this).getAppWidgetInfo(appWidgetId)?.provider?.className.orEmpty()
        // Radar pictures follow the set place for now; the several-places widget picks a list.
        val multi = kind.endsWith("MultiPlaceWidgetReceiver")
        val hasPlace = !kind.contains("Radar")
        // Sizes where this widget has more than one design: pick the look here.
        val looks = familyOf(kind)?.looks.orEmpty()

        setContent {
            BetterWeatherTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    var choice by remember { mutableStateOf(WidgetBackground.GLASS) }
                    var place by remember { mutableStateOf<String?>(null) }
                    var places by remember { mutableStateOf<List<String>>(emptyList()) }
                    var chosen by remember { mutableStateOf<Set<String>>(emptySet()) }
                    val scope = rememberCoroutineScope()
                    val context = this@WidgetSettingsActivity
                    androidx.compose.runtime.LaunchedEffect(Unit) {
                        val prefs = getAppWidgetState<Preferences>(context, PreferencesGlanceStateDefinition, glanceId)
                        choice = WidgetBackground.of(prefs[WidgetBackground.PREF])
                        place = WidgetPlace.of(context, prefs[WidgetData.PLACE]).key
                        chosen = WidgetFamily.chosen(prefs[WidgetFamily.LOOKS])
                        places = WidgetPlace.list(context, prefs[WidgetData.PLACES]).map { it.key }
                            .filter { it != WidgetPlace.GPS || app.betterweather.places.Locator.allowed(context) }
                    }
                    Column(
                        Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(t("Widget settings"), style = MaterialTheme.typography.headlineSmall)
                        if (multi) {
                            Section(t("Places in this widget"))
                            Text(t("Where you are comes first, then your places, up to three in all."), style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            PlaceTicks(places, max = MultiPlaceWidget.MAX) { places = it }
                        } else if (hasPlace) {
                            Section(t("Place"))
                            PlaceChoices(place, menu = false) { place = it }
                            Text(t("You can also tap the place name on the widget to switch."), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        looks.forEach { (slot, designs) ->
                            Section(t("Design at %s", slot))
                            val current = designs.firstOrNull { it.id in chosen } ?: designs.first()
                            Column(Modifier.selectableGroup()) {
                                designs.forEach { d ->
                                    Row(
                                        Modifier.fillMaxWidth().clickable(role = Role.RadioButton) {
                                            chosen = chosen - designs.map { it.id }.toSet() + d.id
                                        }.padding(vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        RadioButton(selected = d == current, onClick = null)
                                        Text(t(d.label), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 12.dp))
                                    }
                                }
                            }
                            Text(t("Shown when the widget is %s; resize it to see the other sizes.", slot), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Section(t("Background"))
                        Column(Modifier.selectableGroup()) {
                            WidgetBackground.entries.forEach { bg ->
                                Row(
                                    Modifier.fillMaxWidth().clickable(role = Role.RadioButton) { choice = bg }.padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(selected = choice == bg, onClick = null)
                                    Column(Modifier.padding(start = 12.dp)) {
                                        Text(t(bg.label) + if (bg.key == app.betterweather.settings.AppSettings.current.widgetBackground) " " + t("(default)") else "", style = MaterialTheme.typography.titleMedium)
                                        Text(t(bg.detail), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        Text(t("In dark mode glass turns dark; transparent and sky stay as they are."), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button(onClick = {
                            scope.launch {
                                updateAppWidgetState(this@WidgetSettingsActivity, glanceId) {
                                    // Picking the app's default keeps the widget following Settings → Widgets.
                                    if (choice.key == app.betterweather.settings.AppSettings.current.widgetBackground) it.remove(WidgetBackground.PREF)
                                    else it[WidgetBackground.PREF] = choice.key
                                    place?.let { p -> it[WidgetData.PLACE] = p }
                                    if (looks.isNotEmpty()) it[WidgetFamily.LOOKS] = chosen.joinToString(";")
                                    if (multi) it[WidgetData.PLACES] = places.joinToString(";")
                                }
                                WidgetRefresh.updateAll(this@WidgetSettingsActivity)
                                finish()
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text(t("Done")) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title.uppercase(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp))
}
