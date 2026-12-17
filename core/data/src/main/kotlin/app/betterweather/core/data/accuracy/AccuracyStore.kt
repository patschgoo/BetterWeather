package app.betterweather.core.data.accuracy

import app.betterweather.core.model.HourlyPoint
import app.betterweather.core.model.PlaceAccuracy

/** Keeps each place's scores and the day-ahead forecasts of sources that have no history of their own. */
interface AccuracyStore {
    suspend fun get(placeKey: String): PlaceAccuracy?
    suspend fun put(accuracy: PlaceAccuracy)
    /** When scores for [placeKey] were last tried, successful or not (epoch seconds), or null. */
    suspend fun lastAttempt(placeKey: String): Long?
    suspend fun setLastAttempt(placeKey: String, at: Long)
    /** Saves [points] as [sourceId]'s day-ahead forecast; a later save for the same hour replaces the earlier one. */
    suspend fun log(placeKey: String, sourceId: String, points: List<HourlyPoint>)
    /** Logged forecasts for hours from [since] on, by source and hour. */
    suspend fun logged(placeKey: String, since: Long): Map<String, Map<Long, HourlyPoint>>
    /** Drops logged hours and scores older than [before]. */
    suspend fun prune(before: Long)
}

/** For tests and previews. */
class InMemoryAccuracyStore : AccuracyStore {
    val scores = mutableMapOf<String, PlaceAccuracy>()
    val attempts = mutableMapOf<String, Long>()
    val logs = mutableMapOf<Pair<String, String>, MutableMap<Long, HourlyPoint>>()
    override suspend fun get(placeKey: String) = scores[placeKey]
    override suspend fun put(accuracy: PlaceAccuracy) { scores[accuracy.placeKey] = accuracy }
    override suspend fun lastAttempt(placeKey: String) = attempts[placeKey]
    override suspend fun setLastAttempt(placeKey: String, at: Long) { attempts[placeKey] = at }
    override suspend fun log(placeKey: String, sourceId: String, points: List<HourlyPoint>) {
        val m = logs.getOrPut(placeKey to sourceId) { mutableMapOf() }
        points.forEach { m[it.time] = it }
    }
    override suspend fun logged(placeKey: String, since: Long) =
        logs.filterKeys { it.first == placeKey }.map { (k, m) -> k.second to m.filterKeys { it >= since } }.filter { it.second.isNotEmpty() }.toMap()
    override suspend fun prune(before: Long) {
        logs.values.forEach { m -> m.keys.removeAll { it < before } }
        scores.values.removeAll { it.computedAt < before }
    }
}
