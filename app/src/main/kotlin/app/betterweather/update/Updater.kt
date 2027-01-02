package app.betterweather.update

import app.betterweather.settings.t

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.content.pm.PackageInstaller
import app.betterweather.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import kotlin.coroutines.coroutineContext

/** A newer build on the GitHub "latest" release. */
data class Release(val versionName: String, val versionCode: Int, val published: Instant, val apkUrl: String, val sizeBytes: Long)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val done: Long, val total: Long) : UpdateState
    data class Installing(val release: Release) : UpdateState
    data class Failed(val message: String, val release: Release? = null) : UpdateState
}

/**
 * Updates from the GitHub release. A check asks GitHub's API for the latest release; nothing about the
 * phone is sent. The release notes carry "versionCode: N", which orders builds that share a version name.
 */
object Updater {
    private const val API = "https://api.github.com/repos/patschgoo/BetterWeather/releases/tags/latest"
    private const val FILE = "updates"
    private const val DAY_MS = 24 * 60 * 60 * 1000L

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state

    /** For tests and screen renders. */
    fun setForTest(s: UpdateState) { _state.value = s }

    fun lastCheck(context: Context): Long = prefs(context).getLong("last_check", 0L)

    /** Today's banner stays away for a week after its ×. */
    fun bannerHidden(context: Context, release: Release): Boolean =
        prefs(context).getInt("dismissed_code", 0) == release.versionCode && System.currentTimeMillis() < prefs(context).getLong("dismissed_until", 0L)

    fun dismissBanner(context: Context, release: Release) {
        prefs(context).edit().putInt("dismissed_code", release.versionCode).putLong("dismissed_until", System.currentTimeMillis() + 7 * DAY_MS).apply()
    }

    /** Once a day when the app opens, if the person has not switched it off. */
    suspend fun checkDaily(context: Context) {
        if (!app.betterweather.settings.AppSettings.current.updateCheck) return
        // Found earlier but not installed: the banner comes back after the app was closed.
        if (_state.value is UpdateState.Idle) found(context)?.let { _state.value = UpdateState.Available(it) }
        if (System.currentTimeMillis() - lastCheck(context) < DAY_MS) return
        check(context, quiet = true)
    }

    suspend fun check(context: Context, quiet: Boolean = false) {
        if (_state.value is UpdateState.Downloading || _state.value is UpdateState.Installing) return
        _state.value = UpdateState.Checking
        _state.value = runCatching { withContext(Dispatchers.IO) { fetch() } }.fold(
            onSuccess = { r ->
                prefs(context).edit().putLong("last_check", System.currentTimeMillis()).apply()
                val newer = r?.takeIf { it.versionCode > BuildConfig.VERSION_CODE }
                remember(context, newer)
                if (newer != null) UpdateState.Available(newer) else UpdateState.UpToDate
            },
            onFailure = { if (quiet) found(context)?.let { UpdateState.Available(it) } ?: UpdateState.Idle else UpdateState.Failed("Couldn't reach GitHub. Check your connection.") },
        )
    }

    /** Keeps the newer release that was found (or that there is none), since [state] is gone once Android closes the app. */
    internal fun remember(context: Context, release: Release?) {
        val json = release?.let { JSONObject().put("name", it.versionName).put("code", it.versionCode).put("at", it.published.toEpochMilli())
            .put("url", it.apkUrl).put("size", it.sizeBytes).toString() }
        prefs(context).edit().putString("found", json).apply()
    }

    /** The release kept by [remember], unless it has been installed meanwhile. */
    internal fun found(context: Context, installed: Int = BuildConfig.VERSION_CODE): Release? = runCatching {
        val o = JSONObject(prefs(context).getString("found", null) ?: return null)
        Release(o.getString("name"), o.getInt("code"), Instant.ofEpochMilli(o.getLong("at")), o.getString("url"), o.getLong("size"))
    }.getOrNull()?.takeIf { it.versionCode > installed }

    /** Parses GitHub's release JSON; null when it has no APK or no build number. */
    fun parse(json: String): Release? {
        val o = JSONObject(json)
        val code = Regex("versionCode:\\s*(\\d+)").find(o.optString("body"))?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val assets = o.optJSONArray("assets") ?: return null
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.optString("name").endsWith(".apk") } ?: return null
        val name = Regex("BetterWeather-(.+)\\.apk").find(apk.optString("name"))?.groupValues?.get(1) ?: BuildConfig.VERSION_NAME
        return Release(name, code, runCatching { Instant.parse(o.optString("published_at")) }.getOrDefault(Instant.EPOCH),
            apk.getString("browser_download_url"), apk.optLong("size"))
    }

    private fun fetch(): Release? {
        val c = URL(API).openConnection() as HttpURLConnection
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "BetterWeather-Android")
        c.connectTimeout = 15_000; c.readTimeout = 15_000
        return try {
            if (c.responseCode != 200) error("HTTP ${c.responseCode}")
            parse(c.inputStream.bufferedReader().readText())
        } finally { c.disconnect() }
    }

    /** Downloads the APK into the app's cache with progress, then installs it (see [install]). */
    suspend fun downloadAndInstall(context: Context, release: Release) {
        _state.value = UpdateState.Downloading(release, 0, release.sizeBytes)
        val file = File(context.cacheDir, "updates/BetterWeather.apk").apply { parentFile?.mkdirs(); delete() }
        val ok = runCatching {
            withContext(Dispatchers.IO) {
                val c = URL(release.apkUrl).openConnection() as HttpURLConnection
                c.instanceFollowRedirects = true
                c.setRequestProperty("User-Agent", "BetterWeather-Android")
                c.connectTimeout = 15_000; c.readTimeout = 30_000
                try {
                    if (c.responseCode != 200) error("HTTP ${c.responseCode}")
                    val total = c.contentLengthLong.takeIf { it > 0 } ?: release.sizeBytes
                    c.inputStream.use { input ->
                        file.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            var done = 0L
                            var last = 0L
                            while (true) {
                                if (!coroutineContext.isActive) error("cancelled")
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                done += n
                                if (done - last > 128 * 1024) { last = done; _state.value = UpdateState.Downloading(release, done, total) }
                            }
                        }
                    }
                } finally { c.disconnect() }
            }
        }.isSuccess
        if (!ok) {
            file.delete()
            // Cancel leaves the update ready to try again.
            if (!coroutineContext.isActive) { _state.value = UpdateState.Available(release); return }
            _state.value = UpdateState.Failed("The download stopped. Try again.", release)
            return
        }
        install(context, release, file)
    }

    private fun inForeground(context: Context): Boolean {
        val info = android.app.ActivityManager.RunningAppProcessInfo()
        android.app.ActivityManager.getMyMemoryState(info)
        return info.importance <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    private const val CHANNEL = "updates"
    private const val NOTE_ID = 20
    private const val STATUS_ACTION = ".UPDATE_STATUS"

    private fun channel(context: Context) {
        if (Build.VERSION.SDK_INT >= 26) context.getSystemService(android.app.NotificationManager::class.java).createNotificationChannel(
            android.app.NotificationChannel(CHANNEL, t("App updates"), android.app.NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = t("When a new version has downloaded") })
    }

    private fun postNote(context: Context, title: String, text: String, tap: android.app.PendingIntent, action: String? = null) {
        if (!app.betterweather.notes.Notes.allowed(context)) return
        channel(context)
        val n = androidx.core.app.NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(app.betterweather.R.drawable.ic_notify)
            .setContentTitle(title).setContentText(text)
            .setContentIntent(tap).setAutoCancel(true)
            .apply { if (action != null) addAction(0, action, tap) }
            .build()
        runCatching { androidx.core.app.NotificationManagerCompat.from(context).notify(NOTE_ID, n) }
    }

    fun cancel(release: Release) { _state.value = UpdateState.Available(release) }

    /**
     * Hands the APK to Android's PackageInstaller from inside the app and asks for no confirm tap. On Android 12+
     * that installs silently whenever BetterWeather installed itself last time; otherwise (older Android, or the
     * first update after installing from the browser) Android answers "needs the person" and [UpdateReceiver]
     * shows its confirm box.
     */
    private suspend fun install(context: Context, release: Release, file: File) {
        // Android asks once to allow BetterWeather to install apps.
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            _state.value = UpdateState.Failed("Allow BetterWeather to install apps, then tap Update again.", release)
            if (inForeground(context)) runCatching {
                context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return
        }
        _state.value = UpdateState.Installing(release)
        prefs(context).edit().putInt("installing_code", release.versionCode).putString("installing_name", release.versionName).apply()
        val installer = context.packageManager.packageInstaller
        val ok = runCatching {
            withContext(Dispatchers.IO) {
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                params.setAppPackageName(context.packageName)
                params.setSize(file.length())
                if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                val id = installer.createSession(params)
                try {
                    installer.openSession(id).use { session ->
                        session.openWrite("BetterWeather.apk", 0, file.length()).use { out ->
                            file.inputStream().use { it.copyTo(out) }
                            session.fsync(out)
                        }
                        // Mutable, so Android can add the result (and its confirm box, when it wants one).
                        val flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                            (if (Build.VERSION.SDK_INT >= 31) android.app.PendingIntent.FLAG_MUTABLE else 0)
                        val status = android.app.PendingIntent.getBroadcast(context, id,
                            Intent(context, UpdateReceiver::class.java).setAction(context.packageName + STATUS_ACTION), flags)
                        session.commit(status.intentSender)
                    }
                } catch (e: Exception) {
                    runCatching { installer.abandonSession(id) }
                    throw e
                }
            }
        }.isSuccess
        if (!ok) { file.delete(); _state.value = UpdateState.Failed("The install didn't finish. Try again.", release) }
    }

    /** Android's answer to [install]. On success the app is replaced and closes, so nothing happens here. */
    internal fun onInstallStatus(context: Context, intent: Intent) {
        val release = (_state.value as? UpdateState.Installing)?.release
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    else intent.getParcelableExtra(Intent.EXTRA_INTENT)) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val name = prefs(context).getString("installing_name", null) ?: release?.versionName ?: ""
                // Android blocks its confirm box from opening while another app is in front: offer it in a notification.
                val shown = inForeground(context) && runCatching { context.startActivity(confirm) }.isSuccess
                if (!shown) postNote(context, t("Update ready"), t("Tap to finish installing version %s.", name),
                    android.app.PendingIntent.getActivity(context, NOTE_ID, confirm,
                        android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT), t("Install"))
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            else -> {
                prefs(context).edit().remove("installing_code").remove("installing_name").apply()
                // Cancel in Android's confirm box leaves the update ready to try again.
                _state.value = if (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, 0) == PackageInstaller.STATUS_FAILURE_ABORTED && release != null)
                    UpdateState.Available(release)
                else UpdateState.Failed("The install didn't finish. Try again.", release)
            }
        }
        File(context.cacheDir, "updates/BetterWeather.apk").takeIf { intent.getIntExtra(PackageInstaller.EXTRA_STATUS, 0) != PackageInstaller.STATUS_PENDING_USER_ACTION }?.delete()
    }

    /** After an update the app has closed and Android doesn't reopen it: say which version is now installed. */
    internal fun onUpdated(context: Context) {
        val p = prefs(context)
        val code = p.getInt("installing_code", 0)
        p.edit().remove("installing_code").remove("installing_name").apply()
        File(context.cacheDir, "updates/BetterWeather.apk").delete()
        if (code == 0 || code > BuildConfig.VERSION_CODE) return
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        postNote(context, t("BetterWeather updated"), t("Now on version %s", BuildConfig.VERSION_NAME),
            android.app.PendingIntent.getActivity(context, NOTE_ID, open,
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT))
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}
