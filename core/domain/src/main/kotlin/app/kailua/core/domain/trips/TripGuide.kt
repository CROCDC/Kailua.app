package app.kailua.core.domain.trips

import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.BoatSource
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.TrueWind
import app.kailua.core.domain.logs.AppLog
import app.kailua.core.nmea.GeoPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Mira cómo va el barco y lo que hay en Navionics: empieza y termina las salidas sola, y en lo demás
 * sugiere. Lo leen la pantalla y el aviso, que así nunca se contradicen.
 */
@Singleton
class TripGuide @Inject constructor(
    private val boat: BoatSource,
    private val trips: TripRepository,
    private val chart: ChartWatch,
    private val log: AppLog,
) {
    private val advisor = MutableStateFlow(TripAdvisor())
    private val _advice = MutableStateFlow<TripAdvice?>(null)
    val advice: StateFlow<TripAdvice?> = _advice.asStateFlow()
    private var failed = false

    /** Hasta que se cancele. */
    suspend fun run() {
        advisor.update(TripAdvisor::restarted)
        try {
            combine(boat.session, trips.current, trips.berths, chart.lastNavigatingMs) { session, trip, berths, chartMs ->
                session.situation(trip, berths, chartMs)
            }
                .collect { now ->
                    advisor.update { it.next(now) }
                    _advice.value = advisor.value.advice
                    advisor.value.action?.let { act(it, now) }
                }
        } finally {
            _advice.value = null
        }
    }

    /** Si no se puede guardar, la conexión sigue y se vuelve a intentar: la acción se repite. */
    private suspend fun act(action: TripAction, now: Situation) {
        val what = when (action) {
            is TripAction.Start -> "${action.because.label}: la salida empieza sola"
            TripAction.Finish -> "Volvió a la amarra: la salida termina sola"
        }
        try {
            when (action) {
                is TripAction.Start -> trips.start(agoMs = now.atMs - action.sinceMs)
                TripAction.Finish -> trips.finish()
            }
            log.event(what)
            failed = false
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            if (!failed) log.error("$what, pero no se pudo guardar", e)
            failed = true
        }
    }

    /** @param other si se eligió [TripAdvice.other]. */
    suspend fun accept(advice: TripAdvice, other: Boolean = false) = when (advice) {
        TripAdvice.STARTED -> answered()
        TripAdvice.FINISH -> trips.finish()
        TripAdvice.ENGINE -> trips.setEngine(if (other) Engine.OUTBOARD else Engine.INBOARD)
    }

    /** Un aviso viejo no hace nada: descartar borra, y tiene que ser lo que se está preguntando. */
    suspend fun reject(advice: TripAdvice) {
        if (_advice.value != advice) return
        answered()
        if (advice == TripAdvice.STARTED) trips.current.first()?.let { trips.delete(it.trip.id) }
    }

    private fun answered() {
        advisor.update(TripAdvisor::answered)
        _advice.value = null
    }

    /** Lo simulado no sale de ninguna amarra. */
    private fun BoatSession.situation(trip: CurrentTrip?, berths: List<GeoPoint>, chartMs: Long?) = Situation(
        atMs = nowMs,
        position = boat.position?.value,
        sogKnots = boat.sog?.value,
        trueWind = boat.tws?.let { TrueWind(it.value, boat.twa?.value, boat.twd?.value, boat.vmg?.value) },
        trip = trip,
        berths = if (source == DataSource.LIVE) berths else emptyList(),
        charting = chartMs != null && nowMs - chartMs <= CHART_MEMORY_MS,
        chartClear = chartMs == null,
        live = source == DataSource.LIVE,
    )

    private companion object {
        /** Lo que vale lo último visto en Navionics, con otra app adelante o la pantalla apagada. */
        const val CHART_MEMORY_MS = 60 * 60_000L
    }
}
