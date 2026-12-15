package app.betterweather.notes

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
import java.time.ZoneId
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

    fun allowed(context: Context): Boolean = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Starts or stops the checks to match the switches, and checks once right away. */
    fun sync(context: Context) {
        val wm = WorkManager.getInstance(context)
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

    suspend fun check(context: Context) {
        val settings = AppSettings.current.notes
        if (settings.onCount == 0 || !allowed(context)) return
        val place = Places.home(context)
        val repo = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java).forecastRepository()
        val forecasts = AppSettings.keep(repo.load(place).forecasts)
        val prefs = context.getSharedPreferences("notes", Context.MODE_PRIVATE)
        val memory = NoteMemory(prefs.getString("rain", null), prefs.getString("evening", null), prefs.getString("morning", null))
        val notes = NoteRules.decide(place.name, forecasts, System.currentTimeMillis() / 1000, ZoneId.systemDefault(), settings, memory)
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
            NotificationChannel(CH_NOW, "Temperature in the status bar", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Silent, always there"; setShowBadge(false); lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC },
            NotificationChannel(CH_RAIN, "Rain heads-up", NotificationManager.IMPORTANCE_HIGH).apply { description = "About an hour before rain" },
            NotificationChannel(CH_NOTES, "Daily notes", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "Morning and evening notes" },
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
