package app.betterweather.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.produceState
import app.betterweather.core.model.AccuracyRules
import app.betterweather.core.model.PlaceAccuracy
import app.betterweather.core.model.SourceScore
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.betterweather.core.model.Condition
import app.betterweather.core.model.PrecipitationUnit
import app.betterweather.core.model.TemperatureUnit
import app.betterweather.core.model.WindUnit
import app.betterweather.ui.theme.LocalDarkTheme
import app.betterweather.ui.theme.SourceColors
import app.betterweather.ui.theme.ThemeChoice
import app.betterweather.widget.WidgetArt
import app.betterweather.widget.WidgetRefresh
import kotlinx.coroutines.launch

/** The Settings tab and the pages it opens. */
enum class SettingsPage { MAIN, NOTIFICATIONS, SOURCES, ABOUT }

/** Every source, in chart order, with the names shown on the Sources page. The regional ones only show up at home. */
internal val SOURCES = listOf(
    "open-meteo:ecmwf_ifs025" to "ECMWF",
    "open-meteo:gfs_seamless" to "GFS (NOAA)",
    "open-meteo:icon_seamless" to "ICON (DWD)",
    "open-meteo:meteofrance_seamless" to "Météo-France",
    "open-meteo:ukmo_seamless" to "UKMO (UK Met Office)",
    "open-meteo:gem_seamless" to "GEM (Canada)",
    "open-meteo:jma_seamless" to "JMA (Japan)",
    "met-norway" to "MET Norway",
    "bright-sky" to "DWD via Bright Sky",
    "open-meteo:ncep_nbm_conus" to "NBM (NOAA)",
    "open-meteo:knmi_harmonie_arome_europe" to "Harmonie (KNMI)",
    "open-meteo:dmi_harmonie_arome_europe" to "Harmonie (DMI)",
    "open-meteo:meteoswiss_icon_seamless" to "ICON-CH (MeteoSwiss)",
    "open-meteo:italia_meteo_arpae_icon_2i" to "ICON-2I (ItaliaMeteo)",
    "open-meteo:chmi_aladin_central_europe_2km" to "ALADIN (CHMI)",
    "open-meteo:cma_grapes_global" to "GRAPES (CMA)",
)

/** Countries (ISO codes) where a regional source is used, for the "Only in …" line on the Sources page. */
internal val SOURCE_HOMES = mapOf(
    "open-meteo:ncep_nbm_conus" to listOf("US"),
    "open-meteo:knmi_harmonie_arome_europe" to listOf("NL", "BE", "LU"),
    "open-meteo:dmi_harmonie_arome_europe" to listOf("DK", "IS", "FO"),
    "open-meteo:meteoswiss_icon_seamless" to listOf("CH", "LI"),
    "open-meteo:italia_meteo_arpae_icon_2i" to listOf("IT"),
    "open-meteo:chmi_aladin_central_europe_2km" to listOf("CZ"),
    "open-meteo:cma_grapes_global" to listOf("CN"),
)

/** "Netherlands, Belgium, Luxembourg" in the app's language. */
internal fun countryNames(codes: List<String>): String =
    codes.joinToString(", ") { java.util.Locale("", it).getDisplayCountry(Fmt.locale) }

@Composable
fun SettingsRoute() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val values by AppSettings.state.collectAsState()
    val update by app.betterweather.update.Updater.state.collectAsState()
    var page by rememberSaveable { mutableStateOf(SettingsPage.MAIN) }
    // Android 13+ asks once before the first notification; the checks start either way and post once allowed.
    val askNotes = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { app.betterweather.notes.Notes.sync(context) }
    BackHandler(page != SettingsPage.MAIN) { page = SettingsPage.MAIN }
    // The home place's accuracy scores, for the Sources page.
    val accuracy by produceState<SourcesAccuracy?>(null, page) {
        if (page == SettingsPage.SOURCES) value = runCatching {
            val home = app.betterweather.places.Places.home(context)
            val service = dagger.hilt.android.EntryPointAccessors.fromApplication(context.applicationContext,
                app.betterweather.widget.WidgetEntryPoint::class.java).accuracy()
            SourcesAccuracy(home.name, service.accuracy(home))
        }.getOrNull()
    }
    // Today's light at your place, for the previews in the "Sun on Today" choice.
    val sunPreview = remember { runCatching { app.betterweather.places.Places.home(context) }.getOrNull()
        ?.let { app.betterweather.today.SunDay.of(it.latitude, it.longitude, java.time.ZoneId.systemDefault()) } }
    SettingsScreen(values, page, onPage = { page = it }, version = remember { versionName(context) }, accuracy = accuracy, sunPreview = sunPreview, onChange = { change ->
        val before = AppSettings.current
        AppSettings.update(context, change)
        val after = AppSettings.current
        if (after.refreshMinutes != before.refreshMinutes) WidgetRefresh.reschedule(context)
        if (after.appIcon != before.appIcon) AppIcon.apply(context, after.appIcon)
        if (after.notes != before.notes || after.changes != before.changes || (app.betterweather.notes.Notes.anyOn() && (after.temperature != before.temperature || after.sourcesOff != before.sourcesOff || after.language != before.language))) {
            app.betterweather.notes.Notes.sync(context)
            if ((after.notes.onCount > before.notes.onCount || (after.changes.on && !before.changes.on)) && !app.betterweather.notes.Notes.allowed(context) && android.os.Build.VERSION.SDK_INT >= 33) {
                askNotes.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        val widgetsShow = listOf(after.temperature, after.wind, after.rain, after.clock24, after.sourcesOff, after.widgetBackground, after.language, after.measuredWeights)
        if (widgetsShow != listOf(before.temperature, before.wind, before.rain, before.clock24, before.sourcesOff, before.widgetBackground, before.language, before.measuredWeights)) {
            scope.launch { runCatching { WidgetRefresh.updateAll(context.applicationContext) } }
        }
    }, onOpenLink = { url -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } },
        update = update, lastCheck = remember(update) { app.betterweather.update.Updater.lastCheck(context) },
        onCheckUpdate = { app.betterweather.update.UpdateJobs.check(context) },
        onUpdate = { r -> app.betterweather.update.UpdateJobs.update(context, r) })
}

private fun versionName(context: Context): String =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "–"

@Composable
fun SettingsScreen(
    values: SettingsValues,
    page: SettingsPage,
    onPage: (SettingsPage) -> Unit,
    onChange: ((SettingsValues) -> SettingsValues) -> Unit,
    version: String = "–",
    onOpenLink: (String) -> Unit = {},
    update: app.betterweather.update.UpdateState = app.betterweather.update.UpdateState.Idle,
    lastCheck: Long = 0L,
    onCheckUpdate: () -> Unit = {},
    onUpdate: (app.betterweather.update.Release) -> Unit = {},
    accuracy: SourcesAccuracy? = null,
    /** The light shown in the sun style previews; Munich today when the place isn't known. */
    sunPreview: app.betterweather.today.SunDay? = null,
) {
    when (page) {
        SettingsPage.MAIN -> MainPage(values, onPage, onChange, version, sunPreview) {
            app.betterweather.update.AppUpdatesRows(update, lastCheck, values.updateCheck, onCheckUpdate, onUpdate) { on -> onChange { it.copy(updateCheck = on) } }
        }
        SettingsPage.NOTIFICATIONS -> SubPage("Notifications", { onPage(SettingsPage.MAIN) }) { NotificationsPage(values, onChange) }
        SettingsPage.SOURCES -> SubPage("Sources", { onPage(SettingsPage.MAIN) }) { SourcesPage(values, onChange, accuracy) }
        SettingsPage.ABOUT -> SubPage("About and privacy", { onPage(SettingsPage.MAIN) }) { AboutPage(version, onOpenLink) }
    }
}

/* ---------- building blocks ---------- */

/** A grey heading above a rounded group, like the phone's own settings. */
@Composable
private fun Group(title: String?, content: @Composable () -> Unit) {
    Column {
        if (title != null) Text(t(title).uppercase(Fmt.locale), style = MaterialTheme.typography.labelMedium, letterSpacing = 0.8.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp, top = 16.dp, bottom = 6.dp))
        else Spacer(Modifier.height(14.dp))
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = 4.dp)) { content() }
        }
    }
}

@Composable
private fun Row2(title: String, sub: String? = null, onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(t(title), style = MaterialTheme.typography.bodyLarge)
            if (sub != null) Text(t(sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // A clear gap before the value, however long either side is in a language.
        Spacer(Modifier.width(12.dp))
        trailing()
    }
}

@Composable
private fun Chevron() = Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Value(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Title(text: String, onBack: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = if (onBack == null) 20.dp else 4.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t("Back")) }
        Text(t(text), style = if (onBack == null) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun SubPage(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Title(title, onBack)
        LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp)) { item { Column { content() } } }
    }
}

/* ---------- the main page: Look, Widgets, Notifications, Units, Sources, About ---------- */

@Composable
private fun MainPage(values: SettingsValues, onPage: (SettingsPage) -> Unit, onChange: ((SettingsValues) -> SettingsValues) -> Unit, version: String,
    sunPreview: app.betterweather.today.SunDay? = null, updates: @Composable () -> Unit = {}) {
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        Title("Settings")
        LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
            item {
                Group("Look") {
                    ThemeCircles(values.theme) { t -> onChange { it.copy(theme = t) } }
                    AppIcons(values.appIcon) { k -> onChange { it.copy(appIcon = k) } }
                    Row2("Language", onClick = { dialog = "language" }) {
                        Value(if (values.language == "en") Lang.EN.label else t("Phone language (%s)", I18n.phone().label))
                    }
                    Row2("Sun on Today", values.sunStyle.label, onClick = { dialog = "sun" }) { Chevron() }
                    Row2("Arrows on far-off values", "Day table: ▲ more, ▼ less than the other sources",
                        onClick = { onChange { it.copy(outlierArrows = !it.outlierArrows) } }) {
                        Switch(checked = values.outlierArrows, onCheckedChange = { v -> onChange { it.copy(outlierArrows = v) } },
                            modifier = Modifier.semantics { contentDescription = t("Arrows on far-off values") })
                    }
                }
            }
            item { Group("Widgets") { WidgetDefaults(values, onChange) } }
            item {
                Group("Notifications") {
                    val n = values.notes
                    val names = listOfNotNull(t("status bar").takeIf { n.statusBar }, t("rain heads-up").takeIf { n.rainSoon },
                        t("evening note").takeIf { n.eveningDisagree }, t("morning note").takeIf { n.morning },
                        t("forecast changes").takeIf { values.changes.on })
                    Row2(t("%s of 5 on", n.onCount + if (values.changes.on) 1 else 0), if (names.isEmpty()) t("All off") else names.joinToString(", ").replaceFirstChar { it.uppercase(Fmt.locale) },
                        onClick = { onPage(SettingsPage.NOTIFICATIONS) }) { Chevron() }
                }
            }
            item {
                Group("Units") {
                    Row2("Temperature", onClick = { dialog = "temperature" }) { Value(if (values.temperature == TemperatureUnit.CELSIUS) "°C" else "°F") }
                    Row2("Wind", onClick = { dialog = "wind" }) { Value(Fmt.windUnit) }
                    Row2("Rain", onClick = { dialog = "rain" }) { Value(Fmt.rainUnit) }
                    Row2("Time", onClick = { dialog = "time" }) { Value(if (values.clock24) t("24-hour") else t("12-hour")) }
                }
            }
            item {
                Group("Sources") {
                    val on = SOURCES.count { it.first !in values.sourcesOff }
                    Row2(t("%s of %s sources on", on, SOURCES.size), "The consensus uses the sources that are on",
                        onClick = { onPage(SettingsPage.SOURCES) }) { Chevron() }
                }
            }
            item { Group("App updates") { updates() } }
            item {
                Group(null) {
                    Row2("About and privacy", t("No ads, no trackers · version %s", version), onClick = { onPage(SettingsPage.ABOUT) }) { Chevron() }
                }
            }
        }
    }
    when (dialog) {
        "temperature" -> Choice("Temperature", listOf("°C" to TemperatureUnit.CELSIUS, "°F" to TemperatureUnit.FAHRENHEIT), values.temperature,
            { dialog = null }) { u -> onChange { it.copy(temperature = u) } }
        "wind" -> Choice("Wind", listOf("km/h" to WindUnit.KILOMETRES_PER_HOUR, "m/s" to WindUnit.METRES_PER_SECOND,
            "mph" to WindUnit.MILES_PER_HOUR, "Knots" to WindUnit.KNOTS, "Beaufort" to WindUnit.BEAUFORT), values.wind,
            { dialog = null }) { u -> onChange { it.copy(wind = u) } }
        "rain" -> Choice("Rain", listOf("Millimetres (mm)" to PrecipitationUnit.MILLIMETRES, "Inches (in)" to PrecipitationUnit.INCHES), values.rain,
            { dialog = null }) { u -> onChange { it.copy(rain = u) } }
        "language" -> Choice("Language", listOf(t("Phone language (%s)", I18n.phone().label) to "phone", Lang.EN.label to "en"), values.language,
            { dialog = null }) { l -> onChange { it.copy(language = l) } }
        "sun" -> SunStyleChoice(values.sunStyle, sunPreview ?: app.betterweather.today.SunDay.of(48.1372, 11.5761, java.time.ZoneId.of("Europe/Berlin")),
            { dialog = null }) { st -> onChange { it.copy(sunStyle = st) } }
        "time" -> Choice("Time", listOf("24-hour (14:30)" to true, "12-hour (2:30 PM)" to false), values.clock24,
            { dialog = null }) { u -> onChange { it.copy(clock24 = u) } }
    }
}

/** The four sun styles, each with a real preview of how it looks on Today (closed). */
@Composable
private fun SunStyleChoice(current: SunStyle, day: app.betterweather.today.SunDay, onDismiss: () -> Unit, onPick: (SunStyle) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(t("Cancel")) } },
        title = { Text(t("Sun on Today")) },
        text = { SunStyleList(current, day, Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) { onPick(it); onDismiss() } },
    )
}

/** The dialog's list: each style with its name and a preview. */
@Composable
internal fun SunStyleList(current: SunStyle, day: app.betterweather.today.SunDay, modifier: Modifier = Modifier, onPick: (SunStyle) -> Unit) {
    val now = System.currentTimeMillis() / 1000
    Column(modifier) {
        SunStyle.entries.forEach { st ->
            Row(Modifier.fillMaxWidth().selectable(selected = st == current, role = Role.RadioButton) { onPick(st) }
                .padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
                RadioButton(selected = st == current, onClick = null)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    app.betterweather.ui.WrapFitText(t(st.label) + if (st == SunStyle.LINE) " · " + t("Default") else "",
                        style = MaterialTheme.typography.bodyLarge, maxLines = 2)
                    Spacer(Modifier.height(6.dp))
                    // Not tappable itself: a tap anywhere on the row picks the style.
                    Box(Modifier.fillMaxWidth()) {
                        if (st == SunStyle.LINE) {
                            val ink = if (LocalDarkTheme.current) Color.White else MaterialTheme.colorScheme.onSurface
                            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                .background(Brush.linearGradient(listOf(Color(0xFF4F8FD8), Color(0xFF2C5E9E)).map { it.copy(alpha = 0.45f) }))
                                .padding(horizontal = 12.dp, vertical = 8.dp)) {
                                app.betterweather.today.SunLine(day.light, day.zone, false, ink, ink.copy(alpha = 0.72f), {})
                            }
                        } else app.betterweather.today.SunCard(st, day, now, false, {})
                        Box(Modifier.matchParentSize().selectable(selected = st == current, role = Role.RadioButton) { onPick(st) })
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> Choice(title: String, options: List<Pair<String, T>>, current: T, onDismiss: () -> Unit, onPick: (T) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(t("Cancel")) } },
        title = { Text(t(title)) },
        text = {
            Column {
                options.forEach { (label, value) ->
                    Row(Modifier.fillMaxWidth().selectable(selected = value == current, role = Role.RadioButton) { onPick(value); onDismiss() }
                        .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = value == current, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(t(label), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
    )
}

/** Look: one colour circle per palette; the app changes at once. */
private data class Swatch(val choice: ThemeChoice, val label: String, val back: Color, val card: Color)

private val SWATCHES = listOf(
    Swatch(ThemeChoice.SYSTEM, "System", Color(0xFFF4FBF9), Color(0xFF2A282E)),
    Swatch(ThemeChoice.LIGHT, "Light", Color(0xFFF4FBF9), Color(0xFFE3EAE8)),
    Swatch(ThemeChoice.SOFT_LIGHT, "Soft light", Color(0xFFECEBE6), Color(0xFFDCDBD5)),
    Swatch(ThemeChoice.DARK_GREY, "Dark grey", Color(0xFF2A282E), Color(0xFF37353C)),
    Swatch(ThemeChoice.BLACK, "Black", Color(0xFF000000), Color(0xFF1E1E1E)),
    Swatch(ThemeChoice.NAVY, "Navy", Color(0xFF1C2D45), Color(0xFF33496A)),
)

@Composable
private fun ThemeCircles(current: ThemeChoice, onPick: (ThemeChoice) -> Unit) = androidx.compose.foundation.layout.BoxWithConstraints {
    // Names under the circles: one size for all six, up to two lines each, with room between neighbours.
    val labelStyle = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    // Measured in the selected name's weight, the wider of the two. When the names can't fit six in a row
    // (long words such as "Dunkelgrau" on a small phone), the circles go into two rows of three.
    val names = SWATCHES.map { t(it.label) }
    val bold = labelStyle.copy(fontWeight = FontWeight.Medium)
    val six = app.betterweather.ui.rememberFitSizeOrNull(names, bold, (maxWidth - 12.dp) / SWATCHES.size - 8.dp, maxLines = 2)
    val perRow = if (six != null) SWATCHES.size else 3
    val labelSize = six ?: app.betterweather.ui.rememberFitSize(names, bold, (maxWidth - 12.dp) / 3 - 8.dp, maxLines = 2)
    Column { SWATCHES.chunked(perRow).forEach { row ->
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        row.forEach { s ->
            val selected = s.choice == current
            Column(
                Modifier.weight(1f).selectable(selected = selected, role = Role.RadioButton) { onPick(s.choice) }
                    .semantics { contentDescription = t("%s look", t(s.label)) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val ring = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                Box(Modifier.size(42.dp).clip(CircleShape).border(if (selected) 3.dp else 1.dp, ring, CircleShape), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(42.dp)) {
                        if (s.choice == ThemeChoice.SYSTEM) {
                            drawRect(s.back)
                            drawPath(Path().apply { moveTo(size.width, 0f); lineTo(size.width, size.height); lineTo(0f, size.height); close() }, s.card)
                        } else {
                            drawRect(s.back)
                            drawCircle(s.card, radius = size.minDimension * 0.2f, center = Offset(size.width / 2, size.height / 2))
                        }
                    }
                }
                Spacer(Modifier.height(5.dp))
                Text(t(s.label), style = labelStyle.copy(fontSize = labelSize), maxLines = 2, fontWeight = if (selected) FontWeight.Medium else null,
                    color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 3.dp))
            }
        }
    }
    } }
}

/** Look: the launcher icon, three to pick from. */
@Composable
private fun AppIcons(current: String, onPick: (String) -> Unit) {
    Text(t("App icon"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, top = 8.dp))
    val night = Brush.linearGradient(listOf(Color(0xFF2A3762), Color(0xFF0D1220)))
    // The three names share one size and may take two lines ("Sonne & / Wolke"), centred under their icons.
    val nameStyle = MaterialTheme.typography.labelMedium.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    val nameSize = app.betterweather.ui.rememberFitSize(AppIcon.CHOICES.map { "✓ " + t(it.label) }, nameStyle,
        (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp - 32.dp - 32.dp - 20.dp) / AppIcon.CHOICES.size - 4.dp, maxLines = 2)
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AppIcon.CHOICES.forEach { c ->
            val selected = c.key == current
            Column(Modifier.weight(1f).selectable(selected = selected, role = Role.RadioButton) { onPick(c.key) }
                .semantics { contentDescription = t("%s app icon", t(c.label)) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(52.dp).clip(CircleShape).background(night)
                    .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)) {
                    // Adaptive-icon foreground is 108 units with the visible circle in the middle 72: draw it 1.5x larger, centred.
                    Image(painterResource(c.foreground), null, Modifier.requiredSize(78.dp).align(Alignment.Center))
                }
                Text((if (selected) "✓ " else "") + t(c.label), style = nameStyle.copy(fontSize = nameSize), maxLines = 2,
                    modifier = Modifier.padding(top = 4.dp),
                    color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    Text(t("Some phones close the app for a moment when the icon changes."), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp))
}

/** Widgets: small previews of the three backgrounds, and how often widgets update. */
@Composable
private fun WidgetDefaults(values: SettingsValues, onChange: ((SettingsValues) -> SettingsValues) -> Unit) {
    Text(t("Background for widgets (each can still pick its own)"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, top = 8.dp))
    val checker = Brush.linearGradient(listOf(Color(0xFF4A5260), Color(0xFF2E343D), Color(0xFF4A5260), Color(0xFF2E343D)), Offset.Zero, Offset(60f, 60f),
        tileMode = androidx.compose.ui.graphics.TileMode.Repeated)
    val options = listOf(
        Triple("sky", "Sky", Brush.linearGradient(listOf(Color(0xFF2F5D9C), Color(0xFF16294A)))),
        Triple("glass", "Glass", androidx.compose.ui.graphics.SolidColor(Color.White.copy(alpha = 0.16f))),
        Triple("clear", "Transparent", androidx.compose.ui.graphics.SolidColor(Color.Black.copy(alpha = 0.08f))),
    )
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        options.forEach { (key, label, brush) ->
            val selected = values.widgetBackground == key
            Column(Modifier.weight(1f).selectable(selected = selected, role = Role.RadioButton) { onChange { it.copy(widgetBackground = key) } },
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(14.dp)).background(checker).background(brush)
                    .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))) {
                    Row(Modifier.align(Alignment.CenterStart).padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(Fmt.temp(2.0), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Light)
                        Spacer(Modifier.width(4.dp))
                        Image(painterResource(WidgetArt.icon(Condition.PARTLY_CLOUDY, false)), null, Modifier.size(24.dp))
                    }
                }
                Text((if (selected) "✓ " else "") + t(label), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp),
                    color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        app.betterweather.ui.WrapFitText(t("Update every"), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(end = 8.dp))
        val steps = listOf(15 to "15 min", 30 to "30 min", 60 to "1 h")
        SingleChoiceSegmentedButtonRow {
            steps.forEachIndexed { i, (m, label) ->
                SegmentedButton(selected = values.refreshMinutes == m, onClick = { onChange { it.copy(refreshMinutes = m) } },
                    shape = SegmentedButtonDefaults.itemShape(i, steps.size)) { app.betterweather.ui.FitText(label, style = androidx.compose.material3.LocalTextStyle.current.copy(fontSize = 12.sp)) }
            }
        }
    }
    Text(t("Drag a widget's edges to resize it: it switches to the design made for that size. Long-press it, then the pencil, to pick its place and, where a size has several, its look."),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 10.dp))
}

/* ---------- Notifications page: a switch each, with a preview ---------- */

@Composable
private fun NotificationsPage(values: SettingsValues, onChange: ((SettingsValues) -> SettingsValues) -> Unit) {
    val n = values.notes
    val context = LocalContext.current
    val setNotes = { f: (NoteSettings) -> NoteSettings -> onChange { it.copy(notes = f(it.notes)) } }
    val pickTime = { minutes: Int, set: (Int) -> Unit ->
        android.app.TimePickerDialog(context, { _, h, m -> set(h * 60 + m) }, minutes / 60, minutes % 60, values.clock24).show()
    }
    Group(null) {
        NoteRow("Temperature in the status bar", "Silent, always there, also on the lock screen", n.statusBar, null, null,
            "${Fmt.temp(2.0)} ${t("Munich")}", "${t("Partly cloudy")} · ${Fmt.temp(5.0)} / ${Fmt.temp(1.0)} · ${t("%s/%s agree", 9, 9)}") { v -> setNotes { it.copy(statusBar = v) } }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        NoteRow("Rain heads-up", "About an hour before rain, when most sources agree", n.rainSoon, null, null,
            t("Rain from %s", Fmt.clock(4 * 60 + 15)), t("%s of %s sources agree", 8, 9) + " · " + t("about %s", Fmt.rain(2.0))) { v -> setNotes { it.copy(rainSoon = v) } }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        NoteRow("Evening note when sources disagree", "About tomorrow's rain", n.eveningDisagree, Fmt.clock(n.eveningAt),
            { pickTime(n.eveningAt) { t -> setNotes { it.copy(eveningAt = t) } } },
            t("Sources disagree about tomorrow"), t("Rain %s depending on the model", "${Fmt.rainValue(2.0)}–${Fmt.rain(9.0)}")) { v -> setNotes { it.copy(eveningDisagree = v) } }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        NoteRow("Morning note on days that need it", "Rain, frost, strong wind or a big disagreement", n.morning, Fmt.clock(n.morningAt),
            { pickTime(n.morningAt) { t -> setNotes { it.copy(morningAt = t) } } },
            t("Frost tonight, rain from %s", Fmt.clock(10 * 60)), t("%s at %s", Fmt.temp(-3.0), Fmt.clock(6 * 60)) + " · " + t("%s/%s agree", 8, 9)) { v -> setNotes { it.copy(morning = v) } }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        ChangeRows(values, onChange, pickTime)
    }
    if ((n.onCount > 0 || values.changes.on) && !app.betterweather.notes.Notes.allowed(context)) {
        Text(t("Notifications are blocked for BetterWeather. Tap here to allow them in the phone's settings."),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
            modifier = Modifier.clickable(role = Role.Button) {
                runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }.padding(12.dp))
    }
    Text(t("All start off. Tap a time to change it."), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(12.dp))
}

@Composable
private fun NoteRow(
    title: String, line: String, on: Boolean, time: String?, onTime: (() -> Unit)?,
    previewTitle: String, previewLine: String, onSwitch: (Boolean) -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t(title), style = MaterialTheme.typography.bodyLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t(line), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f, fill = false))
                    if (time != null && onTime != null) Text(" · $time", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable(role = Role.Button, onClickLabel = t("Change the time"), onClick = onTime))
                }
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked = on, onCheckedChange = onSwitch, modifier = Modifier.semantics { contentDescription = t(title) })
        }
        if (on) Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(20.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(previewTitle, style = MaterialTheme.typography.bodySmall)
                    Text(previewLine, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/* ---------- "When the forecast changes": a switch, three choices and the plans ---------- */

@Composable
private fun ChangeRows(values: SettingsValues, onChange: ((SettingsValues) -> SettingsValues) -> Unit, pickTime: (Int, (Int) -> Unit) -> Unit) {
    val c = values.changes
    val set = { f: (app.betterweather.changes.ChangeSettings) -> app.betterweather.changes.ChangeSettings -> onChange { it.copy(changes = f(it.changes)) } }
    NoteRow("When the forecast changes", "Next 12 hours right away, later days at", c.on, Fmt.clock(c.eveningAt),
        { pickTime(c.eveningAt) { m -> set { it.copy(eveningAt = m) } } },
        t("%s: rain now", t("Tomorrow")), t("Yesterday: %s. Now from %s, about %s", t("dry"), Fmt.clock(12 * 60), Fmt.rain(2.5)) + " · " + t("%s of %s sources agree", 6, 9)) { v -> set { it.copy(on = v) } }
    if (!c.on) return
    Choice("What counts", listOf(app.betterweather.changes.ChangeLevel.RAIN_SNOW to "Rain, snow", app.betterweather.changes.ChangeLevel.WEATHER to "Weather type",
        app.betterweather.changes.ChangeLevel.EVERYTHING to "Everything"), c.level) { v -> set { it.copy(level = v) } }
    Text(when (c.level) {
        app.betterweather.changes.ChangeLevel.RAIN_SNOW -> t("Rain or snow comes or goes.")
        app.betterweather.changes.ChangeLevel.WEATHER -> t("Rain, snow, thunder, frost or strong wind comes or goes.")
        app.betterweather.changes.ChangeLevel.EVERYTHING -> t("Also the high moving 5° or more, or rain doubling.")
    }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp))
    Choice("How far ahead", listOf(2 to t("%s days", 2), 3 to t("%s days", 3), 7 to t("%s days", 7)), c.days) { v -> set { it.copy(days = v) } }
    Choice("Good news too", listOf(true to "Yes", false to "No"), c.better) { v -> set { it.copy(better = v) } }
    Plans(c.plans, onAdd = { p -> set { it.copy(plans = (it.plans + p).sortedWith(compareBy({ x -> x.date }, { x -> x.fromMin }))) } },
        onRemove = { p -> set { it.copy(plans = it.plans - p) } })
}

/** A label and a row of choices, as small segmented buttons. */
@Composable
private fun <T> Choice(label: String, options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 4.dp)) {
        Text(t(label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val labels = options.map { t(it.second) }
        val size = app.betterweather.ui.rememberFitSize(labels, MaterialTheme.typography.labelLarge,
            (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp - 64.dp) / options.size - 32.dp)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            options.forEachIndexed { i, (v, _) ->
                SegmentedButton(selected = v == selected, onClick = { onPick(v) }, shape = SegmentedButtonDefaults.itemShape(i, options.size)) {
                    app.betterweather.ui.FitText(labels[i], style = androidx.compose.material3.LocalTextStyle.current.copy(fontSize = size), minSize = size)
                }
            }
        }
    }
}

/** Plans: a time window on a day, watched closely; every change for it is told, also small ones. */
@Composable
private fun Plans(plans: List<app.betterweather.changes.Plan>, onAdd: (app.betterweather.changes.Plan) -> Unit, onRemove: (app.betterweather.changes.Plan) -> Unit) {
    var adding by remember { mutableStateOf(false) }
    val today = java.time.LocalDate.now()
    Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)) {
        Text(t("Plans"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(t("Every change for these hours is told, also small ones, and a note comes the evening before."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        plans.filter { !it.date.isBefore(today) }.forEach { p ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.bodyLarge)
                    Text(app.betterweather.changes.ChangeNotes.dayName(p.date, today) + ", " +
                        p.date.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.SHORT).withLocale(Fmt.locale)) +
                        " · ${Fmt.clock(p.fromMin)}–${Fmt.clock(p.untilMin)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { onRemove(p) }) { Text(t("Remove")) }
            }
        }
        TextButton(onClick = { adding = true }, contentPadding = PaddingValues(horizontal = 0.dp)) { Text("+ " + t("Add a plan")) }
    }
    if (adding) PlanDialog(onDone = { p -> adding = false; p?.let(onAdd) })
}

@Composable
private fun PlanDialog(onDone: (app.betterweather.changes.Plan?) -> Unit) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(java.time.LocalDate.now().plusDays(1)) }
    var from by remember { mutableStateOf(14 * 60) }
    var until by remember { mutableStateOf(16 * 60) }
    val clock24 = AppSettings.current.clock24
    AlertDialog(
        onDismissRequest = { onDone(null) },
        title = { Text(t("Add a plan")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                androidx.compose.material3.OutlinedTextField(name, { name = it.take(40) }, label = { Text(t("What")) }, singleLine = true)
                TextButton(onClick = {
                    android.app.DatePickerDialog(context, { _, y, m, d -> date = java.time.LocalDate.of(y, m + 1, d) }, date.year, date.monthValue - 1, date.dayOfMonth)
                        .apply { datePicker.minDate = System.currentTimeMillis() - 1000 }.show()
                }) { Text(t("Day") + ": " + date.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(Fmt.locale))) }
                Row {
                    TextButton(onClick = { android.app.TimePickerDialog(context, { _, h, m -> from = h * 60 + m; if (until <= from) until = minOf(from + 60, 24 * 60 - 1) }, from / 60, from % 60, clock24).show() }) {
                        Text(t("From") + " " + Fmt.clock(from)) }
                    TextButton(onClick = { android.app.TimePickerDialog(context, { _, h, m -> until = h * 60 + m }, until / 60, until % 60, clock24).show() }) {
                        Text(t("Until") + " " + Fmt.clock(until)) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = until > from, onClick = {
                onDone(app.betterweather.changes.Plan(java.util.UUID.randomUUID().toString().take(8), name.trim().ifEmpty { t("Plan") }, date, from, until))
            }) { Text(t("Add")) }
        },
        dismissButton = { TextButton(onClick = { onDone(null) }) { Text(t("Cancel")) } },
    )
}

/* ---------- Sources page: a switch per source, with how accurate each was ---------- */

/** What the Sources page shows about accuracy: the home place's name and its scores (null: none worked out yet). */
data class SourcesAccuracy(val place: String, val accuracy: PlaceAccuracy?)

@Composable
private fun SourcesPage(values: SettingsValues, onChange: ((SettingsValues) -> SettingsValues) -> Unit, accuracy: SourcesAccuracy? = null) {
    val dark = LocalDarkTheme.current
    val onCount = SOURCES.count { it.first !in values.sourcesOff }
    val acc = accuracy?.accuracy
    val station = acc?.station
    val measured = values.measuredWeights && station != null
    val intro = when {
        !values.measuredWeights || accuracy == null ->
            t("The consensus (the median and how many agree) uses the sources that are on. At least one stays on.")
        station == null && acc == null -> t("Checking the sources against a weather station near %s. This takes a moment the first time.", accuracy.place)
        station == null -> t("%s: no weather station within %s, so local models count double and the rest once.", accuracy.place, distance(AccuracyRules.MAX_STATION_KM))
        else -> t("Each source is checked against what the weather station %s (%s away) really measured over the last %s days. The more accurate ones count more in the median.",
            station.name, distance(station.distanceKm), AccuracyRules.DAYS)
    }
    Text(intro, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
    Group(null) {
        Row2("Count accurate sources more", "Off: local models count double, the rest once") {
            Switch(checked = values.measuredWeights, onCheckedChange = { v -> onChange { it.copy(measuredWeights = v) } },
                modifier = Modifier.semantics { contentDescription = t("Count accurate sources more") })
        }
    }
    val scores = acc?.scores.orEmpty().associateBy { it.sourceId }
    Group(null) {
        SOURCES.forEach { (id, name) ->
            val on = id !in values.sourcesOff
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).background(SourceColors.color(id, dark), CircleShape))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.bodyLarge)
                    val score = scores[id]
                    val line = if (!measured) null else when {
                        score != null && !score.measuring -> scoreLine(score)
                        // Open-Meteo keeps no past forecasts for some regional models: nothing to say about them.
                        score == null && id.startsWith("open-meteo:") -> null
                        else -> t("Still measuring · %s of %s days", (score?.hours ?: 0) / 24, AccuracyRules.MIN_HOURS / 24)
                    }
                    val sub = line ?: when {
                        id == "bright-sky" -> t("Where a DWD weather station is nearby")
                        else -> SOURCE_HOMES[id]?.let { t("Only in %s", countryNames(it)) }
                    }
                    if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val score = scores[id]
                if (measured && score != null && !score.measuring) {
                    Spacer(Modifier.width(8.dp))
                    WeightBar(score.weight)
                    Spacer(Modifier.width(8.dp))
                }
                Switch(checked = on, enabled = !on || onCount > 1, modifier = Modifier.semantics { contentDescription = name },
                    onCheckedChange = { v -> onChange { s -> s.copy(sourcesOff = if (v) s.sourcesOff - id else s.sourcesOff + id) } })
            }
        }
    }
}

/** "±1.1° · rain right 9 of 10 · counts fully", in the person's units. */
private fun scoreLine(s: SourceScore): String = buildList {
    s.tempErrorC?.let { add("±" + String.format(Fmt.locale, "%.1f°", it * if (AppSettings.current.temperature == app.betterweather.core.model.TemperatureUnit.FAHRENHEIT) 1.8 else 1.0)) }
    s.rainRight?.let { add(t("rain right %s of %s", Math.round(it * 10), 10)) }
    add(when {
        s.weight >= 0.95 -> t("counts fully")
        s.weight >= 0.6 -> t("counts a bit less")
        else -> t("counts less")
    })
}.joinToString(" · ")

/** Kilometres, or miles where the wind is in mph. */
private fun distance(km: Double): String =
    if (AppSettings.current.wind == app.betterweather.core.model.WindUnit.MILES_PER_HOUR) "${Math.round(km / 1.609)} mi" else "${Math.round(km)} km"

/** How much a source counts, as a short bar (full: counts fully). */
@Composable
private fun WeightBar(weight: Double) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val fill = MaterialTheme.colorScheme.primary
    Box(Modifier.width(34.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(track)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(weight.toFloat().coerceIn(0.05f, 1f)).clip(RoundedCornerShape(3.dp)).background(fill))
    }
}

/* ---------- About and privacy ---------- */

@Composable
private fun AboutPage(version: String, onOpenLink: (String) -> Unit) {
    Group(null) {
        Text(t("No ads, no trackers, no account. Your places and settings stay on this phone; only rounded coordinates (about 1 km) go to the weather services."),
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
    }
    Group("Data sources and licences") {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(t("Open-Meteo: weather data by Open-Meteo.com, licensed under CC BY 4.0. Models: ECMWF, NOAA GFS, DWD ICON, Météo-France, UK Met Office, Environment Canada GEM, JMA."), style = MaterialTheme.typography.bodySmall)
            Text(t("Regional models, used only in their own country: NOAA NBM, KNMI, DMI, MeteoSwiss, ItaliaMeteo-ARPAE, CHMI, CMA."), style = MaterialTheme.typography.bodySmall)
            Text(t("MET Norway: weather data from the Norwegian Meteorological Institute (api.met.no), licensed under CC BY 4.0."), style = MaterialTheme.typography.bodySmall)
            Text(t("Bright Sky: data and rain radar from Deutscher Wetterdienst (DWD) via brightsky.dev."), style = MaterialTheme.typography.bodySmall)
            Text(t("Accuracy check: measurements from DWD stations (via Bright Sky) and airport weather reports from NOAA's Aviation Weather Center (aviationweather.gov); past forecasts from Open-Meteo's Previous Runs API."), style = MaterialTheme.typography.bodySmall)
            Text(t("Maps: OpenFreeMap, © OpenStreetMap contributors. Place search: Open-Meteo geocoding (GeoNames)."), style = MaterialTheme.typography.bodySmall)
        }
    }
    Group(null) {
        Row2("Source code", "github.com/patschgoo/BetterWeather", onClick = { onOpenLink("https://github.com/patschgoo/BetterWeather") }) { Chevron() }
        Row2("Version") { Value(version) }
    }
}
