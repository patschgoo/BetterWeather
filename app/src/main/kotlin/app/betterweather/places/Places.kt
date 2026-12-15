package app.betterweather.places

import android.content.Context
import app.betterweather.compare.CompareViewModel
import app.betterweather.core.model.Location
import org.json.JSONArray
import org.json.JSONObject

/**
 * The person's places: their favourites (the first is "your place") and the last rough fix of
 * where they are. Kept on the phone in plain preferences, so widgets can read them without the app.
 * Favourites are edited on the Places screen (a later step); until then the list is the default place.
 */
object Places {
    private const val FILE = "places"
    private const val FAVOURITES = "favourites"
    private const val HERE = "here"

    /** A rough fix of where the person is: coordinates rounded to about 1 km, the town's name and when it was taken. */
    data class Here(val location: Location, val at: Long)

    fun favourites(context: Context): List<Location> {
        val raw = prefs(context).getString(FAVOURITES, null) ?: return listOf(CompareViewModel.DEFAULT_LOCATION)
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).map { read(array.getJSONObject(it)) }
        }.getOrNull()?.takeIf { it.isNotEmpty() } ?: listOf(CompareViewModel.DEFAULT_LOCATION)
    }

    fun setFavourites(context: Context, places: List<Location>) {
        prefs(context).edit().putString(FAVOURITES, JSONArray(places.map(::write)).toString()).apply()
        _changes.value++
    }

    private val _changes = kotlinx.coroutines.flow.MutableStateFlow(0)
    /** Ticks whenever the favourites change, so open screens can follow your place. */
    val changes: kotlinx.coroutines.flow.StateFlow<Int> = _changes

    /** The set place: the first favourite. */
    fun home(context: Context): Location = favourites(context).first()

    fun here(context: Context): Here? = prefs(context).getString(HERE, null)?.let { raw ->
        runCatching { JSONObject(raw).let { Here(read(it), it.getLong("at")) } }.getOrNull()
    }

    fun setHere(context: Context, here: Here) {
        prefs(context).edit().putString(HERE, write(here.location).put("at", here.at).toString()).apply()
    }

    /** "Not now" on the card that asks for approximate location: don't ask again. */
    fun askedForLocation(context: Context): Boolean = prefs(context).getBoolean("asked", false)
    fun setAskedForLocation(context: Context) { prefs(context).edit().putBoolean("asked", true).apply() }

    /** Stable key for a favourite, used in widget settings: its rounded coordinates. */
    fun key(location: Location): String = "fav:" + location.cacheKey

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun read(o: JSONObject) = Location(
        o.getString("name"), o.getDouble("lat"), o.getDouble("lon"),
        if (o.has("cc") && !o.isNull("cc")) o.getString("cc") else null,
    )

    private fun write(l: Location) = JSONObject().put("name", l.name).put("lat", l.latitude).put("lon", l.longitude).put("cc", l.countryCode ?: JSONObject.NULL)
}

/** What a widget shows: where the person is, or one of their places. Stored per widget as "gps" or "fav:<lat>,<lon>". */
sealed interface WidgetPlace {
    val key: String

    data object WhereIAm : WidgetPlace { override val key = GPS }
    data class Favourite(val location: Location) : WidgetPlace { override val key = Places.key(location) }

    companion object {
        const val GPS = "gps"

        /** The place a stored key stands for. Unknown or removed places fall back to the set place. */
        fun of(context: Context, key: String?): WidgetPlace {
            if (key == GPS) return WhereIAm
            val favourites = Places.favourites(context)
            return Favourite(favourites.firstOrNull { Places.key(it) == key } ?: favourites.first())
        }

        /** Ordered keys of a several-places widget, e.g. "gps;fav:48.1372,11.5761". Default: where I am, then the set place. */
        fun list(context: Context, stored: String?): List<WidgetPlace> {
            val keys = stored?.split(';')?.filter { it.isNotBlank() } ?: listOf(GPS, Places.key(Places.home(context)))
            return keys.map { of(context, it) }.distinct()
        }
    }
}

/** A place resolved to coordinates: where I am uses the last fix, or the set place until there is one. */
data class ResolvedPlace(val location: Location, val followsYou: Boolean)

fun WidgetPlace.resolve(context: Context): ResolvedPlace = when (this) {
    is WidgetPlace.Favourite -> ResolvedPlace(location, false)
    WidgetPlace.WhereIAm -> Places.here(context)?.let { ResolvedPlace(it.location, true) } ?: ResolvedPlace(Places.home(context), false)
}
