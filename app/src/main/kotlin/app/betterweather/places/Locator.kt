package app.betterweather.places

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import android.os.CancellationSignal
import app.betterweather.core.data.maps.ReverseGeocoder
import app.betterweather.core.model.Location
import app.betterweather.widget.WidgetEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Finds roughly where the person is, with "approximate location" only. Coordinates are rounded to
 * about 1 km before they are stored or sent anywhere; the town's name comes from OpenStreetMap.
 */
object Locator {
    private const val MAX_AGE_MS = 60 * 60 * 1000L

    fun allowed(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Whether location is switched on for the phone as a whole. */
    fun on(context: Context): Boolean = runCatching { LocationManagerCompat.isLocationEnabled(manager(context)) }.getOrDefault(true)

    /**
     * Updates the stored fix when it is older than an hour (or [force]) and returns it. Returns the
     * old fix when no new one comes, and null without permission. [quick] only reads the phone's
     * last known position, which is all a background worker may do.
     */
    suspend fun update(context: Context, force: Boolean = false, quick: Boolean = false): Places.Here? {
        val old = Places.here(context)
        if (!allowed(context)) return old
        val now = System.currentTimeMillis()
        if (!force && old != null && now - old.at < MAX_AGE_MS) return old
        val raw = runCatching { if (quick) lastKnown(context) else current(context) ?: lastKnown(context) }.getOrNull() ?: return old
        val lat = ReverseGeocoder.round(raw.latitude)
        val lon = ReverseGeocoder.round(raw.longitude)
        // Same spot as before: keep its name and skip the lookup.
        val name = if (old != null && old.location.latitude == lat && old.location.longitude == lon) old.location.name
        else runCatching { geocoder(context).townAt(lat, lon) }.getOrNull() ?: old?.location?.name?.takeIf { near(old.location, lat, lon) } ?: "%.2f, %.2f".format(java.util.Locale.ROOT, lat, lon)
        val here = Places.Here(Location(name, lat, lon), now)
        Places.setHere(context, here)
        return here
    }

    private fun near(l: Location, lat: Double, lon: Double) = kotlin.math.abs(l.latitude - lat) < 0.05 && kotlin.math.abs(l.longitude - lon) < 0.05

    private fun geocoder(context: Context): ReverseGeocoder =
        EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java).reverseGeocoder()

    private fun manager(context: Context) = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    @SuppressLint("MissingPermission") // checked in update()
    private fun lastKnown(context: Context): android.location.Location? {
        val lm = manager(context)
        return listOf(LocationManager.NETWORK_PROVIDER, "fused", LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
            .maxByOrNull { it.time }
    }

    @SuppressLint("MissingPermission") // checked in update()
    private suspend fun current(context: Context): android.location.Location? {
        val lm = manager(context)
        val provider = if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) LocationManager.NETWORK_PROVIDER else return null
        return withTimeoutOrNull(15_000) {
            suspendCancellableCoroutine { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                LocationManagerCompat.getCurrentLocation(lm, provider, signal, ContextCompat.getMainExecutor(context)) { cont.resume(it) }
            }
        }
    }
}
