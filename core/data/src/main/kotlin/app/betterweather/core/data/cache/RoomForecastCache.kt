package app.betterweather.core.data.cache

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import app.betterweather.core.model.SourceForecast
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Entity(tableName = "forecast_cache", primaryKeys = ["providerId", "locationKey"])
data class ForecastCacheEntity(
    val providerId: String,
    val locationKey: String,
    val fetchedAt: Long,
    /** JSON list of [SourceForecast]. */
    val forecastsJson: String,
)

@Dao
interface ForecastCacheDao {
    @Query("SELECT * FROM forecast_cache WHERE providerId = :providerId AND locationKey = :locationKey")
    suspend fun get(providerId: String, locationKey: String): ForecastCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ForecastCacheEntity)

    @Query("DELETE FROM forecast_cache WHERE fetchedAt < :epochSeconds")
    suspend fun deleteOlderThan(epochSeconds: Long)
}

@Database(
    entities = [ForecastCacheEntity::class, app.betterweather.core.data.accuracy.AccuracyEntity::class,
        app.betterweather.core.data.accuracy.ForecastLogEntity::class],
    version = 2, exportSchema = true,
)
abstract class BetterWeatherDatabase : RoomDatabase() {
    abstract fun forecastCacheDao(): ForecastCacheDao
    abstract fun accuracyDao(): app.betterweather.core.data.accuracy.AccuracyDao

    companion object {
        fun create(context: Context): BetterWeatherDatabase =
            Room.databaseBuilder(context, BetterWeatherDatabase::class.java, "betterweather.db")
                // The cache only holds re-fetchable data and the accuracy log refills within days, so a schema
                // change may simply drop it.
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}

class RoomForecastCache(private val dao: ForecastCacheDao) : ForecastCache {
    override suspend fun get(providerId: String, locationKey: String): CachedForecast? =
        dao.get(providerId, locationKey)?.let { e ->
            runCatching { CachedForecastCodec.decode(e.forecastsJson) }.getOrNull()?.let {
                CachedForecast(e.providerId, e.locationKey, e.fetchedAt, it)
            }
        }

    override suspend fun put(entry: CachedForecast) = dao.upsert(
        ForecastCacheEntity(
            providerId = entry.providerId,
            locationKey = entry.locationKey,
            fetchedAt = entry.fetchedAt,
            forecastsJson = CachedForecastCodec.encode(entry.forecasts),
        ),
    )

    override suspend fun deleteOlderThan(epochSeconds: Long) = dao.deleteOlderThan(epochSeconds)
}

/** JSON encoding of cached forecasts. */
object CachedForecastCodec {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val serializer = ListSerializer(SourceForecast.serializer())

    fun encode(forecasts: List<SourceForecast>): String = json.encodeToString(serializer, forecasts)
    fun decode(text: String): List<SourceForecast> = json.decodeFromString(serializer, text)
}
