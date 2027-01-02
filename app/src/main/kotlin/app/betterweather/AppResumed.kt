package app.betterweather

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter

/**
 * Ticks when the app comes back to the front. Android can keep it in memory for days, and without this its screens would
 * go on showing the "now" of the last visit.
 */
object AppResumed {
    private val ticks = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    fun tick() { ticks.tryEmit(Unit) }

    /** Every return to the front. */
    val all: Flow<Unit> = ticks

    /** Ticks for a screen whose last load (epoch ms, [loadedAt]) is more than [afterMs] ago. */
    fun stale(afterMs: Long = 5 * 60_000L, loadedAt: () -> Long): Flow<Unit> =
        ticks.filter { System.currentTimeMillis() - loadedAt() !in 0..afterMs }
}
