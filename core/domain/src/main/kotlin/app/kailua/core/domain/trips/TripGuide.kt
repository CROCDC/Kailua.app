package app.kailua.core.domain.trips

import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.BoatSource
import app.kailua.core.domain.TrueWind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/** Mira cómo va el barco y sugiere. Lo leen la pantalla y el aviso, que así nunca se contradicen. */
@Singleton
class TripGuide @Inject constructor(private val boat: BoatSource, private val trips: TripRepository) {
    private val advisor = MutableStateFlow(TripAdvisor())
    private val _advice = MutableStateFlow<TripAdvice?>(null)
    val advice: StateFlow<TripAdvice?> = _advice.asStateFlow()

    /** Hasta que se cancele. */
    suspend fun run() {
        advisor.value = TripAdvisor()
        try {
            combine(boat.session, trips.current) { session, trip -> session.situation(trip) }.collect { now ->
                advisor.update { it.next(now) }
                _advice.value = advisor.value.advice
            }
        } finally {
            _advice.value = null
        }
    }

    suspend fun accept(advice: TripAdvice) = when (advice) {
        TripAdvice.START -> trips.start()
        TripAdvice.FINISH -> trips.finish()
        TripAdvice.ENGINE -> trips.setEngine(true)
    }

    fun reject() {
        advisor.update(TripAdvisor::reject)
        _advice.value = null
    }

    private fun BoatSession.situation(trip: CurrentTrip?) = Situation(
        atMs = nowMs,
        position = boat.position?.value,
        sogKnots = boat.sog?.value,
        trueWind = boat.tws?.let { TrueWind(it.value, boat.twa?.value, boat.twd?.value, boat.vmg?.value) },
        trip = trip,
    )
}
