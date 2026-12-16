package app.betterweather.update

import app.betterweather.settings.t

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.betterweather.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Runs the download outside any one screen, so leaving Settings doesn't stop it. */
object UpdateJobs {
    private var job: Job? = null
    private val scope = CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)

    fun check(context: Context) { scope.launch { Updater.check(context.applicationContext) } }

    fun update(context: Context, release: Release) {
        job?.cancel()
        job = scope.launch { Updater.downloadAndInstall(context.applicationContext, release) }
    }

    fun cancel(release: Release) { job?.cancel(); Updater.cancel(release) }
}

/** Settings → App updates: the Check / Update button, what was found, and the daily-check switch. */
@Composable
fun AppUpdatesRows(state: UpdateState, lastCheck: Long, dailyOn: Boolean, onCheck: () -> Unit, onUpdate: (Release) -> Unit, onDaily: (Boolean) -> Unit) {
    val checked = if (lastCheck > 0) " · " + t("checked") + " " + DateUtils.getRelativeTimeSpanString(lastCheck, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS) else ""
    val (sub, button) = when (state) {
        is UpdateState.Checking -> t("Looking for a new version…") to null
        is UpdateState.Available -> t("Version %s → %s is ready", BuildConfig.VERSION_NAME, state.release.versionName) to t("Update")
        is UpdateState.Downloading -> t("Downloading…") to null
        is UpdateState.Installing -> t("Installing version %s…", state.release.versionName) to null
        is UpdateState.UpToDate -> t("You have the newest version (%s)", BuildConfig.VERSION_NAME) + checked to t("Check")
        is UpdateState.Failed -> t(state.message) to (if (state.release != null) t("Update") else t("Check"))
        UpdateState.Idle -> t("Version %s", BuildConfig.VERSION_NAME) + checked to t("Check")
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(t("Check for updates"), style = MaterialTheme.typography.bodyLarge)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (button != null) {
            Spacer(Modifier.width(8.dp))
            Button(onClick = {
                val r = (state as? UpdateState.Available)?.release ?: (state as? UpdateState.Failed)?.release
                if (r != null) onUpdate(r) else onCheck()
            }) { Text(button) }
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(t("Look for new versions"), style = MaterialTheme.typography.bodyLarge)
            Text(t("Once a day when you open the app"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        androidx.compose.material3.Switch(checked = dailyOn, onCheckedChange = onDaily)
    }
    Text(t("A check asks GitHub for the newest release; GitHub sees your IP address, like when you open its website. Nothing else is sent."),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 10.dp))
}

/** Today: a small banner while a new version is ready; × hides it for a week. */
@Composable
fun UpdateBanner() {
    val context = LocalContext.current
    val state by Updater.state.collectAsState()
    val r = (state as? UpdateState.Available)?.release ?: return
    var hidden by remember(r) { mutableIntStateOf(if (Updater.bannerHidden(context, r)) 1 else 0) }
    if (hidden == 1) return
    UpdateBannerCard(r, onUpdate = { UpdateJobs.update(context, r) }, onClose = { Updater.dismissBanner(context, r); hidden = 1 })
}

@Composable
fun UpdateBannerCard(r: Release, onUpdate: () -> Unit, onClose: () -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Row(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(30.dp).background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
                Text("↓", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(t("New version ready"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Text(t("Version %s → %s", BuildConfig.VERSION_NAME, r.versionName), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Button(onClick = onUpdate) { Text(t("Update")) }
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, t("Hide for a week")) }
        }
    }
}

/** While an update downloads and installs: a sheet with progress. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateSheet() {
    val state by Updater.state.collectAsState()
    val s = when (val st = state) {
        is UpdateState.Downloading -> st
        // Installing: the full bar stays up until Android closes the app to replace it.
        is UpdateState.Installing -> UpdateState.Downloading(st.release, 1, 1)
        else -> return
    }
    val installing = state is UpdateState.Installing
    ModalBottomSheet(onDismissRequest = { UpdateJobs.cancel(s.release) }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        DownloadContent(s, installing) { UpdateJobs.cancel(s.release) }
    }
}

@Composable
fun DownloadContent(s: UpdateState.Downloading, installing: Boolean = false, onCancel: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(t("Version %s → %s", BuildConfig.VERSION_NAME, s.release.versionName), style = MaterialTheme.typography.titleLarge)
        val mb = { b: Long -> String.format(app.betterweather.settings.Fmt.locale, "%.1f", b / 1_048_576.0) }
        Text(if (installing) t("Installing version %s…", s.release.versionName) else if (s.total > 0) t("Downloading · %s of %s MB", mb(s.done), mb(s.total)) else t("Downloading…"),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (s.total > 0) LinearProgressIndicator(progress = { (s.done.toFloat() / s.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(6.dp))
        else LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(6.dp))
        // Android 12+ installs updates without a confirm tap; older Android always asks.
        Text(if (android.os.Build.VERSION.SDK_INT >= 31) t("The update installs by itself and BetterWeather closes for a moment. The first time, Android asks you to allow BetterWeather to install apps and may ask once to confirm.")
            else t("Android then asks you to confirm the install. The first time, it asks you to allow BetterWeather to install apps."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!installing) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { OutlinedButton(onClick = onCancel) { Text(t("Cancel")) } }
    }
}
