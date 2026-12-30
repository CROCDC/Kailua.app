package app.kailua.core.data.trips

import app.kailua.core.data.MonotonicClock
import app.kailua.core.data.WallClock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * La hora de una salida nunca retrocede: si el equipo se corrige la hora navegando, las muestras
 * siguen en orden y sin pisarse.
 */
@Singleton
internal class TripClock @Inject constructor(private val wall: WallClock, private val monotonic: MonotonicClock) {
    private var offsetMs: Long? = null

    @Synchronized
    fun nowMs(): Long = monotonic.nowMs() + (offsetMs ?: (wall.instant().toEpochMilli() - monotonic.nowMs()).also { offsetMs = it })

    /** Después de [lastMs], que se guardó antes de que se cerrara la app. */
    @Synchronized
    fun continueAfter(lastMs: Long) {
        val behindMs = lastMs + 1 - nowMs()
        if (behindMs > 0) offsetMs = offsetMs!! + behindMs
    }
}
