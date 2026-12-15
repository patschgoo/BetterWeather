package app.betterweather.widget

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
import app.betterweather.ui.theme.BetterWeatherTheme
import kotlinx.coroutines.launch

/** Opens when a widget is placed, and again from the launcher's widget settings. */
class WidgetSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appWidgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        // Placing the widget without choosing keeps the default (Transparent).
        setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        val glanceId = GlanceAppWidgetManager(this).getGlanceIdBy(appWidgetId)

        setContent {
            BetterWeatherTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    var choice by remember { mutableStateOf(WidgetBackground.CLEAR) }
                    val scope = rememberCoroutineScope()
                    androidx.compose.runtime.LaunchedEffect(Unit) {
                        val prefs = getAppWidgetState<Preferences>(this@WidgetSettingsActivity, PreferencesGlanceStateDefinition, glanceId)
                        choice = WidgetBackground.of(prefs[WidgetBackground.PREF])
                    }
                    Column(Modifier.safeDrawingPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Widget background", style = MaterialTheme.typography.headlineSmall)
                        Column(Modifier.selectableGroup()) {
                            WidgetBackground.entries.forEach { bg ->
                                Row(
                                    Modifier.fillMaxWidth().clickable(role = Role.RadioButton) { choice = bg }.padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(selected = choice == bg, onClick = null)
                                    Column(Modifier.padding(start = 12.dp)) {
                                        Text(bg.label + if (bg == WidgetBackground.CLEAR) " (default)" else "", style = MaterialTheme.typography.titleMedium)
                                        Text(bg.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        Text("In dark mode every widget switches to dark glass.", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button(onClick = {
                            scope.launch {
                                updateAppWidgetState(this@WidgetSettingsActivity, glanceId) { it[WidgetBackground.PREF] = choice.key }
                                WidgetRefresh.updateAll(this@WidgetSettingsActivity)
                                finish()
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Done") }
                    }
                }
            }
        }
    }
}
