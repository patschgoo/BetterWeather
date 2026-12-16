package app.betterweather.notes

import app.betterweather.settings.t

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.betterweather.MainActivity
import app.betterweather.R
import app.betterweather.places.Places
import app.betterweather.settings.AppSettings
import app.betterweather.widget.WidgetEntryPoint
import dagger.hilt.android.EntryPointAccessors
import app.betterweather.core.model.placeZone
import java.time.ZoneId
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/** Posts the notifications the person switched on in Settings, checked every 15 minutes while any is on. */
object Notes {
    private const val WORK = "notes"
    private const val CH_NOW = "now"
    private const val CH_RAIN = "rain"
    private const val CH_NOTES = "notes"
    private const val ID_STATUS = 1
    private const val ID_RAIN = 2
    private const val ID_EVENING = 3
    private const val ID_MORNING = 4
    private const val ALARM_MORNING = 10
    private const val ALARM_EVENING = 11

    fun allowed(context: Context): Boolean = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Starts or stops the checks to match the switches, and checks once right away. */
    fun sync(context: Context) {
        val wm = WorkManager.getInstance(context)
        armAlarms(context)
        if (AppSettings.current.notes.onCount == 0) {
            wm.cancelUniqueWork(WORK)
            NotificationManagerCompat.from(context).cancel(ID_STATUS)
            return
        }
        if (!AppSettings.current.notes.statusBar) NotificationManagerCompat.from(context).cancel(ID_STATUS)
        val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<NotesWorker>(15, TimeUnit.MINUTES).setConstraints(net).build())
        wm.enqueueUniqueWork("$WORK-now", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<NotesWorker>().setConstraints(net).build())
    }

    /**
     * The 15-minute check can be held back for an hour or more while the phone sleeps at night, which would skip the
     * morning or evening note. So each of them also gets an alarm at its set time that runs the check. Alarms are lost
     * on restart; every check sets them again.
     */
    fun armAlarms(context: Context) {
        val settings = AppSettings.current.notes
        val am = context.getSystemService(android.app.AlarmManager::class.java) ?: return
        listOf(Triple(ALARM_MORNING, settings.morning, settings.morningAt), Triple(ALARM_EVENING, settings.eveningDisagree, settings.eveningAt))
            .forEach { (code, on, at) ->
                val pi = PendingIntent.getBroadcast(context, code, Intent(context, NotesAlarm::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                if (!on) { am.cancel(pi); return@forEach }
                runCatching { am.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, nextAlarm(System.currentTimeMillis(), at, ZoneId.systemDefault()), pi) }
            }
    }

    /** The next time (epoch ms) a minute after [at] (minutes after midnight), so the check sees it inside the note's window. */
    fun nextAlarm(nowMs: Long, at: Int, zone: ZoneId): Long {
        val now = java.time.Instant.ofEpochMilli(nowMs).atZone(zone)
        var t = now.toLocalDate().atTime(at / 60, at % 60).plusMinutes(1).atZone(zone)
        if (!t.isAfter(now)) t = now.toLocalDate().plusDays(1).atTime(at / 60, at % 60).plusMinutes(1).atZone(zone)
        return t.toInstant().toEpochMilli()
    }

    suspend fun check(context: Context) {
        armAlarms(context)
        val settings = AppSettings.current.notes
        if (settings.onCount == 0 || !allowed(context)) return
        val place = Places.home(context)
        val repo = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java).forecastRepository()
        val all = repo.load(place).forecasts
        val forecasts = AppSettings.keep(all)
        val prefs = context.getSharedPreferences("notes", Context.MODE_PRIVATE)
        val memory = NoteMemory(prefs.getString("rain", null), prefs.getString("evening", null), prefs.getString("morning", null))
        val notes = NoteRules.decide(place.name, forecasts, System.currentTimeMillis() / 1000, all.placeZone(), settings, memory,
            java.time.ZoneId.systemDefault())
        channels(context)
        val edit = prefs.edit()
        notes.forEach { n ->
            when (n.kind) {
                NoteKind.STATUS -> post(context, ID_STATUS, status(context, n))
                NoteKind.RAIN_SOON -> { post(context, ID_RAIN, plain(context, CH_RAIN, n)); edit.putString("rain", n.key) }
                NoteKind.EVENING -> { if (n.title.isNotEmpty()) post(context, ID_EVENING, plain(context, CH_NOTES, n)); edit.putString("evening", n.key.substringAfter(':')) }
                NoteKind.MORNING -> { if (n.title.isNotEmpty()) post(context, ID_MORNING, plain(context, CH_NOTES, n)); edit.putString("morning", n.key.substringAfter(':')) }
            }
        }
        edit.apply()
    }

    private fun post(context: Context, id: Int, n: android.app.Notification) {
        if (allowed(context)) runCatching { NotificationManagerCompat.from(context).notify(id, n) }
    }

    private fun channels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(listOf(
            NotificationChannel(CH_NOW, t("Temperature in the status bar"), NotificationManager.IMPORTANCE_LOW).apply {
                description = t("Silent, always there"); setShowBadge(false); lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC },
            NotificationChannel(CH_RAIN, t("Rain heads-up"), NotificationManager.IMPORTANCE_HIGH).apply { description = t("About an hour before rain") },
            NotificationChannel(CH_NOTES, t("Daily notes"), NotificationManager.IMPORTANCE_DEFAULT).apply { description = t("Morning and evening notes") },
        ))
    }

    private fun open(context: Context) = PendingIntent.getActivity(context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE)

    private fun status(context: Context, n: Note) = NotificationCompat.Builder(context, CH_NOW)
        .setSmallIcon(n.tempC?.let { tempIcon(context, it) } ?: IconCompat.createWithResource(context, R.drawable.ic_notify))
        .setContentTitle(n.title).setContentText(n.text)
        .setOngoing(true).setSilent(true).setOnlyAlertOnce(true).setShowWhen(false)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setPriority(NotificationCompat.PRIORITY_LOW)
        .setContentIntent(open(context)).build()

    private fun plain(context: Context, channel: String, n: Note) = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_notify).setContentTitle(n.title).setContentText(n.text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(n.text))
        .setAutoCancel(true).setContentIntent(open(context)).build()

    /** The temperature as the status bar icon: white numbers on transparent, as Android draws small icons. */
    fun tempIcon(context: Context, celsius: Double): IconCompat {
        val px = (24 * context.resources.displayMetrics.density).roundToInt().coerceAtLeast(24)
        val text = app.betterweather.settings.Fmt.temp(celsius)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textAlign = Paint.Align.CENTER
            textSize = px * (if (text.length <= 3) 0.62f else 0.48f)
        }
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawText(text, px / 2f, px / 2f - (paint.descent() + paint.ascent()) / 2, paint)
        return IconCompat.createWithBitmap(bmp)
    }
}

class NotesWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { Notes.check(applicationContext) }
        return Result.success()
    }
}

/** The morning or evening alarm: runs the check right away, without waiting for the next 15-minute check. */
class NotesAlarm : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
            try {
                // While the phone sleeps there may be no network; the check then uses the last forecast it has.
                kotlinx.coroutines.withTimeoutOrNull(25_000) { runCatching { Notes.check(app) } }
            } finally {
                runCatching { Notes.armAlarms(app) }
                pending.finish()
            }
        }
    }
}
