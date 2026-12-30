package app.kailua.core.data.trips

import android.database.sqlite.SQLiteException
import app.kailua.core.data.MonotonicClock
import app.kailua.core.data.everySecond
import app.kailua.core.domain.AisCheck
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.BoatSource
import app.kailua.core.domain.Measurement
import app.kailua.core.domain.logs.AppLog
import app.kailua.core.domain.normalize180
import app.kailua.core.domain.trips.RecentTrack
import app.kailua.core.domain.trips.Sample
import app.kailua.core.domain.trips.TripRecorder
import app.kailua.core.domain.trips.TripRepository
import app.kailua.core.nmea.GeoPoint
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
    private var lastTransmission: AisCheck.Transmission? = null

    override suspend fun run(): Nothing {
        lastTransmission = boat.session.value.diagnostics.ais.lastTransmission
        monotonic.everySecond { recordOrLog() }
    }

    private suspend fun recordOrLog() {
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
        val sent = newTransmission(session)
        val trip = dao.current()
        if (trip == null) {
            session.sample(clock.nowMs(), sent)?.let { recent.add(session.source, it) }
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
        session.sample(nowMs, sent)?.let { dao.insert(it.toRow(trip.id)) }
    }

    /** Dónde emitió el AIS desde la vez pasada, o null. */
    private fun newTransmission(session: BoatSession): GeoPoint? {
        val last = session.diagnostics.ais.lastTransmission
        return last?.position.takeIf { last != lastTransmission }.also { lastTransmission = last }
    }

    /** Null si no hay nada que guardar. */
    private fun BoatSession.sample(atMs: Long, aisSent: GeoPoint?): Sample? {
        fun <T : Any> Measurement<T>?.fresh(): T? = this?.takeUnless(boat::isStale)?.value
        val ais = diagnostics.ais
        val sample = Sample(
            atMs = atMs,
            position = boat.position.fresh(),
            sogKnots = boat.sog.fresh(),
            cogDeg = boat.cog.fresh(),
            awaDeg = boat.awa.fresh()?.let { normalize180(it - alignmentDeg) },
            awsKnots = boat.aws.fresh(),
            aisSent = aisSent,
        )
        // Lo escuchado hace un rato no alcanza: sin conexión llenaría la salida de muestras vacías.
        if (sample == Sample(atMs)) return null
        return if (ais.heard == 0 && ais.ownReports == 0) sample else sample.copy(aisHeard = ais.heardLately(nowMs))
    }

    companion object {
        /** Tanto tiempo sin datos es que se olvidó de terminarla. */
        const val ABANDONED_MS = 6 * 3_600_000L
    }
}
