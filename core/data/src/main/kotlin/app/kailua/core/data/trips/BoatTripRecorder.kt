package app.kailua.core.data.trips

import android.database.sqlite.SQLiteException
import app.kailua.core.data.MonotonicClock
import app.kailua.core.data.everySecond
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.BoatSource
import app.kailua.core.domain.Measurement
import app.kailua.core.domain.logs.AppLog
import app.kailua.core.domain.normalize180
import app.kailua.core.domain.trips.RecentTrack
import app.kailua.core.domain.trips.Sample
import app.kailua.core.domain.trips.TripRecorder
import app.kailua.core.domain.trips.TripRepository
import javax.inject.Inject

/** Graba la salida en curso. Si Android mata la app, al volver sigue la misma. */
internal class BoatTripRecorder @Inject constructor(
    private val boat: BoatSource,
    private val dao: TripDao,
    private val trips: TripRepository,
    private val clock: TripClock,
    private val monotonic: MonotonicClock,
    private val recent: RecentTrack,
    private val log: AppLog,
) : TripRecorder {
    private var failing = false

    override suspend fun run(): Nothing = monotonic.everySecond {
        try {
            record()
            if (failing) log.event("La salida se vuelve a grabar")
            failing = false
        } catch (e: SQLiteException) {
            // Sin lugar en el equipo: se pierde este segundo, no la conexión. Se sigue intentando.
            if (!failing) log.error("La salida no se está grabando", e)
            failing = true
        }
    }

    private suspend fun record() {
        val session = boat.session.value
        val trip = dao.current()
        if (trip == null) {
            session.sample(clock.nowMs()).takeUnless { it.isEmpty() }?.let { recent.add(session.source, it) }
            return
        }
        val lastMs = dao.lastSample(trip.id)?.atMs ?: trip.startedMs
        clock.continueAfter(lastMs)
        val nowMs = clock.nowMs()
        if (nowMs - lastMs > ABANDONED_MS) {
            trips.finish()
            return
        }
        // Lo simulado no se mezcla con lo navegado, ni al revés.
        if (session.source.name != trip.source) return
        val sample = session.sample(nowMs)
        if (!sample.isEmpty()) dao.insert(sample.toRow(trip.id))
    }

    private fun BoatSession.sample(atMs: Long): Sample {
        fun <T : Any> Measurement<T>?.fresh(): T? = this?.takeUnless(boat::isStale)?.value
        return Sample(
            atMs = atMs,
            position = boat.position.fresh(),
            sogKnots = boat.sog.fresh(),
            cogDeg = boat.cog.fresh(),
            awaDeg = boat.awa.fresh()?.let { normalize180(it - alignmentDeg) },
            awsKnots = boat.aws.fresh(),
        )
    }

    private fun Sample.isEmpty() = this == Sample(atMs)

    companion object {
        /** Tanto tiempo sin datos es que se olvidó de terminarla. */
        const val ABANDONED_MS = 6 * 3_600_000L
    }
}
