package app.betterweather.changes

import android.content.Context
import app.betterweather.core.model.Condition
import app.betterweather.core.model.Location
import app.betterweather.core.model.SourceForecast
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** What changed for a place since yesterday, for Today, Compare and the changes widget. */
data class ChangeView(val changes: List<Change>, val before: Snapshot?, val after: Snapshot, val zone: ZoneId) {
    val hasBaseline: Boolean get() = before != null
    /** The place's date when these changes were worked out. */
    val today: java.time.LocalDate get() = java.time.Instant.ofEpochSecond(after.takenAt).atZone(zone).toLocalDate()
}

/**
 * Keeps the consensus forecast of each place about once an hour for 30 hours, on the phone, so the app can say what
 * changed since the same time yesterday. Every place the app or a widget loads is kept, whether the notification is on
 * or not, so Today and Compare can show the changes too.
 */
object ChangeStore {
    private const val KEEP_HOURS = 30
    private const val EVERY_MINUTES = 50
    /** 2: rain, condition and gusts are for the hour that starts at the time. */
    private const val FORMAT = 2

    /** Set by tests: snapshots by place key instead of files. */
    @Volatile var override: MutableMap<String, List<Snapshot>>? = null

    private fun file(context: Context, place: Location) = File(File(context.filesDir, "changes").apply { mkdirs() }, place.cacheKey.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".json")

    @Synchronized
    fun load(context: Context, place: Location): List<Snapshot> {
        override?.let { return it[place.cacheKey].orEmpty() }
        val f = file(context, place)
        if (!f.exists()) return emptyList()
        return runCatching { decode(f.readText()) }.getOrDefault(emptyList())
    }

    @Synchronized
    private fun save(context: Context, place: Location, snaps: List<Snapshot>) {
        override?.let { it[place.cacheKey] = snaps; return }
        runCatching { file(context, place).writeText(encode(snaps)) }
    }

    /**
     * Keeps [forecasts] as the newest snapshot (unless one was kept less than 50 minutes ago) and returns the changes
     * since 24 hours ago, with the person's settings for what counts. With [keep] off nothing is stored, for forecasts
     * that may be old.
     */
    fun record(context: Context, place: Location, forecasts: List<SourceForecast>, zone: ZoneId, now: Long = System.currentTimeMillis() / 1000,
               keep: Boolean = true): ChangeView? {
        if (forecasts.isEmpty()) return null
        val after = ChangeRules.snapshot(forecasts, now, zone)
        var snaps = load(context, place).filter { now - it.takenAt < KEEP_HOURS * 3600L }
        if (keep && snaps.none { now - it.takenAt < EVERY_MINUTES * 60L }) {
            snaps = (snaps + after).sortedBy { it.takenAt }
            save(context, place, snaps)
        }
        val before = ChangeRules.baseline(snaps.filter { it.takenAt < now - 3600 }, now)
        val s = app.betterweather.settings.AppSettings.current.changes
        val changes = before?.let { ChangeRules.changes(it, after, now, zone, s.level, maxOf(s.days, 3), place) }.orEmpty()
            .filter { s.better || it.worse != false }
        return ChangeView(changes, before, after, zone)
    }

    /** Drops snapshots of places that were not loaded for two days. */
    fun prune(context: Context) {
        val dir = File(context.filesDir, "changes")
        dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 2 * 86_400_000L }?.forEach { it.delete() }
    }

    fun encode(snaps: List<Snapshot>): String = JSONArray().apply {
        snaps.forEach { s ->
            put(JSONObject().put("v", FORMAT).put("t", s.takenAt).put("n", s.sources).put("h", JSONArray().apply {
                s.hours.forEach { h ->
                    put(JSONArray().put(h.time).put(h.tempC?.let { round1(it) } ?: JSONObject.NULL).put(round1(h.rainMm, 100.0))
                        .put(h.condition.ordinal).put(h.wetSources).put(h.gustKmh?.let { round1(it) } ?: JSONObject.NULL))
                }
            }))
        }
    }.toString()

    fun decode(text: String): List<Snapshot> {
        val a = JSONArray(text)
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val h = o.getJSONArray("h")
            val hours = (0 until h.length()).map { j ->
                val r = h.getJSONArray(j)
                SnapHour(r.getLong(0), if (r.isNull(1)) null else r.getDouble(1), r.getDouble(2),
                    Condition.entries.getOrElse(r.getInt(3)) { Condition.CLOUDY }, r.getInt(4), if (r.isNull(5)) null else r.getDouble(5))
            }
            Snapshot(o.getLong("t"), o.getInt("n"), if (o.optInt("v", 1) >= FORMAT) hours else fromHourEnds(hours))
        }
    }

    /** Until January 2027 rain was kept at the end of its hour; moved to the start, or an update would look like a change. */
    private fun fromHourEnds(hours: List<SnapHour>): List<SnapHour> {
        val byTime = hours.associateBy { it.time }
        return hours.map { h -> byTime[h.time + 3600]?.let { h.copy(rainMm = it.rainMm, condition = it.condition, wetSources = it.wetSources, gustKmh = it.gustKmh) } ?: h }
    }

    private fun round1(v: Double, f: Double = 10.0) = Math.round(v * f) / f

    /* ---------- what was told ---------- */

    fun memory(context: Context): ChangeMemory {
        val p = context.getSharedPreferences("changes", Context.MODE_PRIVATE)
        return runCatching { decodeMemory(p.getString("memory", null) ?: return ChangeMemory()) }.getOrDefault(ChangeMemory())
    }

    fun saveMemory(context: Context, m: ChangeMemory) {
        context.getSharedPreferences("changes", Context.MODE_PRIVATE).edit().putString("memory", encodeMemory(m)).apply()
    }

    fun encodeMemory(m: ChangeMemory): String = JSONObject()
        .put("told", JSONObject().apply { m.told.forEach { (k, v) -> put(k, v) } })
        .put("worse", JSONObject().apply { m.lastWorse.forEach { (k, v) -> put(k, JSONArray().put(v.first).put(v.second)) } })
        .put("shaky", JSONObject().apply { m.shaky.forEach { (k, v) -> put(k, JSONArray().put(v.since).put(v.sig).put(v.changedAt)) } })
        .put("evening", m.eveningDate ?: JSONObject.NULL).toString()

    fun decodeMemory(text: String): ChangeMemory {
        val o = JSONObject(text)
        fun keys(x: JSONObject) = x.keys().asSequence().toList()
        val told = o.optJSONObject("told")?.let { x -> keys(x).associateWith { x.getLong(it) } }.orEmpty()
        val worse = o.optJSONObject("worse")?.let { x -> keys(x).associateWith { x.getJSONArray(it).let { a -> a.getBoolean(0) to a.getLong(1) } } }.orEmpty()
        val shaky = o.optJSONObject("shaky")?.let { x -> keys(x).associateWith { x.getJSONArray(it).let { a -> Shaky(a.getLong(0), a.getString(1), a.getLong(2)) } } }.orEmpty()
        return ChangeMemory(told, worse, shaky, if (o.isNull("evening")) null else o.optString("evening"))
    }

    /* ---------- plans ---------- */

    fun encodePlans(plans: List<Plan>): String = JSONArray().apply {
        plans.forEach { p -> put(JSONObject().put("id", p.id).put("name", p.name).put("date", p.date.toString()).put("from", p.fromMin).put("until", p.untilMin)) }
    }.toString()

    fun decodePlans(text: String?): List<Plan> = runCatching {
        val a = JSONArray(text ?: return emptyList())
        (0 until a.length()).map { i -> a.getJSONObject(i).let { o ->
            Plan(o.getString("id"), o.getString("name"), LocalDate.parse(o.getString("date")), o.getInt("from"), o.getInt("until")) } }
    }.getOrDefault(emptyList())
}
