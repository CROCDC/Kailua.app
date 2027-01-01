package app.kailua.core.data.trips

import app.kailua.core.data.AppScope
import app.kailua.core.domain.BoatSource
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.settings.SettingsRepository
import app.kailua.core.domain.trips.CurrentTrip
import app.kailua.core.domain.trips.Engine
import app.kailua.core.domain.trips.ExportedTrip
import app.kailua.core.domain.trips.RecentTrack
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.trips.Sample
import app.kailua.core.domain.trips.TripAnalysis
import app.kailua.core.domain.trips.TripCorrection
import app.kailua.core.domain.trips.TripEvent
import app.kailua.core.domain.trips.TripExport
import app.kailua.core.domain.trips.TripRecord
import app.kailua.core.domain.trips.TripRepository
import app.kailua.core.domain.trips.TripSummary
import app.kailua.core.domain.trips.berths
import app.kailua.core.domain.trips.milesBetween
import app.kailua.core.nmea.GeoPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.FileNotFoundException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class RoomTripRepository @Inject constructor(
    private val dao: TripDao,
    private val boat: BoatSource,
    private val settings: SettingsRepository,
    private val clock: TripClock,
    private val files: TripFiles,
    private val recent: RecentTrack,
    @AppScope scope: CoroutineScope,
) : TripRepository {

    /** Dos toques seguidos no pueden abrir dos salidas. */
    private val lock = Mutex()

    @OptIn(ExperimentalCoroutinesApi::class)
    override val current: Flow<CurrentTrip?> = dao.observeCurrent().distinctUntilChanged()
        .flatMapLatest { row ->
            if (row == null) {
                flowOf(null)
            } else {
                combine(dao.observeEvents(row.id), progress(row.id)) { events, progress ->
                    CurrentTrip(row.toTrip(), events.map(EventRow::toEvent), progress.miles, progress.last, progress.start)
                }
            }
        }
        .shareIn(scope, SharingStarted.WhileSubscribed(STOP_AFTER_MS, replayExpirationMillis = 0), replay = 1)

    override val finished: Flow<List<TripSummary>> = dao.observeFinished().map { rows -> rows.map(TripRow::toSummary) }

    private data class Progress(val miles: Double, val last: Sample?, val start: GeoPoint?)

    /** Suma lo ya navegado una sola vez, y de ahí en más cada muestra nueva. */
    private fun progress(tripId: Long): Flow<Progress> = flow {
        val saved = dao.samples(tripId).map(SampleRow::toSample)
        var progress = Progress(saved.zipWithNext(::milesBetween).sum(), saved.lastOrNull(), saved.firstNotNullOfOrNull { it.position })
        emit(progress)
        dao.observeLastSample(tripId).filterNotNull().map(SampleRow::toSample).collect { sample ->
            val last = progress.last
            if (last != null && sample.atMs <= last.atMs) return@collect
            progress = Progress(
                miles = progress.miles + (last?.let { milesBetween(it, sample) } ?: 0.0),
                last = sample,
                start = progress.start ?: sample.position,
            )
            emit(progress)
        }
    }

    /** Solo mira las últimas: de donde se mudó hace años no hace falta acordarse. */
    override val berths: Flow<List<GeoPoint>> = dao.observeFinished().distinctUntilChanged().map { rows ->
        rows.filter { it.source == DataSource.LIVE.name }.take(BERTH_TRIPS)
            .flatMap { listOfNotNull(dao.firstFix(it.id), dao.lastFix(it.id)) }
            .map(SampleRow::toSample)
            .berths()
    }

    override suspend fun start(agoMs: Long) = lock.withLock {
        if (dao.current() == null) {
            val source = boat.session.value.source
            val nowMs = clock.nowMs()
            // Lo que ya es de la anterior no entra en ésta.
            val freeMs = if (agoMs > 0) dao.lastFinished()?.endedMs ?: 0 else 0
            val startedMs = (nowMs - agoMs).coerceAtLeast(freeMs + 1).coerceAtMost(nowMs)
            val sailed = if (agoMs > 0) recent.since(startedMs, source) else emptyList()
            val sails = settings.settings.first().usualSails
            dao.insert(
                TripRow(startedMs = startedMs, source = source.name),
                sailed.map { it.toRow(tripId = 0) },
                if (sails.isUp) listOf(TripEvent.SailsChanged(startedMs, sails).toRow(tripId = 0)) else emptyList(),
            )
        }
    }

    /** Una olvidada termina con su último dato, no cuando se la encontró. */
    override suspend fun finish() {
        lock.withLock {
            val open = dao.current() ?: return
            val lastMs = dao.lastSample(open.id)?.atMs ?: open.startedMs
            val nowMs = clock.nowMs()
            val row = open.copy(endedMs = if (nowMs - lastMs > BoatTripRecorder.ABANDONED_MS) lastMs else maxOf(nowMs, lastMs))
            dao.update(row.copy(summary = summaryOf(record(row))))
        }
    }

    private suspend fun summaryOf(record: TripRecord): SummaryColumns =
        TripAnalysis(record, settings.settings.first().alignmentDeg).summary.toColumns()

    override suspend fun correct(tripId: Long, correction: TripCorrection): TripCorrection.Undo? = lock.withLock {
        val row = dao.trip(tripId) ?: return null
        val record = record(row)
        val corrected = correction.applyTo(record.trip, record.events)
        if (corrected == record.events) return null
        val summary = if (row.endedMs == null) null else summaryOf(record.copy(events = corrected))
        dao.correct(row.copy(summary = summary), corrected.map { it.toRow(tripId) })
        TripCorrection.Undo(corrected, previous = record.events)
    }

    override suspend fun resumeLast() = lock.withLock {
        if (dao.current() == null) dao.lastFinished()?.let { dao.update(it.copy(endedMs = null, summary = null)) }
    }

    override suspend fun setSails(sails: Sails) = add { TripEvent.SailsChanged(it, sails) }

    override suspend fun setEngine(engine: Engine?, powerPercent: Int?) = add { TripEvent.EngineChanged(it, engine, powerPercent) }

    override suspend fun addNote(text: String) = add { TripEvent.Note(it, text) }

    private suspend fun add(event: (atMs: Long) -> TripEvent) = lock.withLock {
        dao.current()?.let { dao.insert(event(clock.nowMs()).toRow(it.id)) } ?: Unit
    }

    override suspend fun load(tripId: Long): TripRecord? = dao.trip(tripId)?.let { record(it) }

    private suspend fun record(row: TripRow) =
        TripRecord(row.toTrip(), dao.samples(row.id).map(SampleRow::toSample), dao.events(row.id).map(EventRow::toEvent))

    override suspend fun delete(tripId: Long) = dao.delete(tripId)

    override suspend fun export(tripId: Long, format: TripExport): ExportedTrip {
        val record = load(tripId) ?: throw FileNotFoundException("No existe la salida $tripId")
        return files.export(TripAnalysis(record, settings.settings.first().alignmentDeg), format)
    }

    private companion object {
        const val STOP_AFTER_MS = 5_000L
        const val BERTH_TRIPS = 50
    }
}
