package app.betterweather.update

import app.betterweather.settings.t

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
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
        if (System.currentTimeMillis() - lastCheck(context) < DAY_MS) return
        check(context, quiet = true)
    }

    suspend fun check(context: Context, quiet: Boolean = false) {
        if (_state.value is UpdateState.Downloading) return
        _state.value = UpdateState.Checking
        _state.value = runCatching { withContext(Dispatchers.IO) { fetch() } }.fold(
            onSuccess = { r ->
                prefs(context).edit().putLong("last_check", System.currentTimeMillis()).apply()
                if (r != null && r.versionCode > BuildConfig.VERSION_CODE) UpdateState.Available(r) else UpdateState.UpToDate
            },
            onFailure = { if (quiet) UpdateState.Idle else UpdateState.Failed("Couldn't reach GitHub. Check your connection.") },
        )
    }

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

    /** Downloads the APK into the app's cache with progress, then hands it to Android's installer. */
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
        _state.value = UpdateState.Available(release)
        // Android blocks the install screen from opening while another app is in front, so say so in a notification.
        if (!inForeground(context)) { notifyReady(context, release, file); return }
        install(context, file)
    }

    private fun inForeground(context: Context): Boolean {
        val info = android.app.ActivityManager.RunningAppProcessInfo()
        android.app.ActivityManager.getMyMemoryState(info)
        return info.importance <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    private const val CHANNEL = "updates"
    private const val NOTE_ID = 20

    /** "Update ready · Version 1.0.0 from 16 Dec has downloaded. Tap to install." Tapping opens Android's installer. */
    private fun notifyReady(context: Context, release: Release, file: File) {
        if (!app.betterweather.notes.Notes.allowed(context)) return
        if (Build.VERSION.SDK_INT >= 26) context.getSystemService(android.app.NotificationManager::class.java).createNotificationChannel(
            android.app.NotificationChannel(CHANNEL, t("App updates"), android.app.NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = t("When a new version has downloaded") })
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        val tap = android.app.PendingIntent.getActivity(context, NOTE_ID, view,
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
        val n = androidx.core.app.NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(app.betterweather.R.drawable.ic_notify)
            .setContentTitle(t("Update ready"))
            .setContentText(t("Version %s from %s has downloaded. Tap to install.", release.versionName, releaseDay(release)))
            .setContentIntent(tap).setAutoCancel(true)
            .addAction(0, t("Install"), tap)
            .build()
        runCatching { androidx.core.app.NotificationManagerCompat.from(context).notify(NOTE_ID, n) }
    }

    fun cancel(release: Release) { _state.value = UpdateState.Available(release) }

    private fun install(context: Context, file: File) {
        // Android asks once to allow BetterWeather to install apps.
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            _state.value = UpdateState.Failed("Allow BetterWeather to install apps, then tap Update again.",
                (state.value as? UpdateState.Available)?.release)
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}
