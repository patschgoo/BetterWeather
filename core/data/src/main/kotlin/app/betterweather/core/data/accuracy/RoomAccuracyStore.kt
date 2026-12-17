package app.betterweather.core.data.accuracy

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import app.betterweather.core.model.HourlyPoint
import app.betterweather.core.model.PlaceAccuracy
import kotlinx.serialization.json.Json

/** One place's scores, as JSON of [PlaceAccuracy]. */
@Entity(tableName = "accuracy", primaryKeys = ["placeKey"])
data class AccuracyEntity(val placeKey: String, val computedAt: Long, val lastAttempt: Long, val json: String?)

/** One source's day-ahead forecast for one hour at one place. */
@Entity(tableName = "forecast_log", primaryKeys = ["placeKey", "sourceId", "time"])
data class ForecastLogEntity(
    val placeKey: String,
    val sourceId: String,
    val time: Long,
    val temperatureC: Double?,
    val windSpeedMs: Double?,
    val precipitationMm: Double?,
)

@Dao
interface AccuracyDao {
    @Query("SELECT * FROM accuracy WHERE placeKey = :placeKey")
    suspend fun get(placeKey: String): AccuracyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AccuracyEntity)

    @Query("DELETE FROM accuracy WHERE lastAttempt < :before")
    suspend fun deleteOlderThan(before: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun log(rows: List<ForecastLogEntity>)

    @Query("SELECT * FROM forecast_log WHERE placeKey = :placeKey AND time >= :since")
    suspend fun logged(placeKey: String, since: Long): List<ForecastLogEntity>

    @Query("DELETE FROM forecast_log WHERE time < :before")
    suspend fun deleteLogOlderThan(before: Long)
}

class RoomAccuracyStore(private val dao: AccuracyDao) : AccuracyStore {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    override suspend fun get(placeKey: String): PlaceAccuracy? = dao.get(placeKey)?.json?.let {
        runCatching { json.decodeFromString(PlaceAccuracy.serializer(), it) }.getOrNull()
    }

    override suspend fun put(accuracy: PlaceAccuracy) {
        val last = dao.get(accuracy.placeKey)?.lastAttempt ?: accuracy.computedAt
        dao.upsert(AccuracyEntity(accuracy.placeKey, accuracy.computedAt, last, json.encodeToString(PlaceAccuracy.serializer(), accuracy)))
    }

    override suspend fun lastAttempt(placeKey: String): Long? = dao.get(placeKey)?.lastAttempt

    override suspend fun setLastAttempt(placeKey: String, at: Long) {
        val e = dao.get(placeKey)
        dao.upsert(e?.copy(lastAttempt = at) ?: AccuracyEntity(placeKey, 0, at, null))
    }

    override suspend fun log(placeKey: String, sourceId: String, points: List<HourlyPoint>) =
        dao.log(points.map { ForecastLogEntity(placeKey, sourceId, it.time, it.temperatureC, it.windSpeedMs, it.precipitationMm) })

    override suspend fun logged(placeKey: String, since: Long): Map<String, Map<Long, HourlyPoint>> =
        dao.logged(placeKey, since).groupBy { it.sourceId }.mapValues { (_, rows) ->
            rows.associate { it.time to HourlyPoint(it.time, temperatureC = it.temperatureC, windSpeedMs = it.windSpeedMs, precipitationMm = it.precipitationMm) }
        }

    override suspend fun prune(before: Long) {
        dao.deleteLogOlderThan(before)
        dao.deleteOlderThan(before)
    }
}
