package app.kailua.core.domain.routes

import app.kailua.core.domain.trips.TripAdvice
import app.kailua.core.domain.trips.TripGuide
import app.kailua.core.domain.trips.TripRepository
import javax.inject.Inject

/** Arrancar una derrota es también empezar la salida. Si ya hay una en curso, la derrota se suma a esa. */
class StartRoute @Inject constructor(
    private val trips: TripRepository,
    private val guide: TripGuide,
    private val routes: RouteRepository,
) {
    suspend operator fun invoke(routeId: Long) {
        // Si ya habías zarpado y te lo estaba preguntando, la salida empieza donde soltaste, no acá.
        if (guide.advice.value == TripAdvice.START) guide.accept(TripAdvice.START) else trips.start()
        routes.follow(routeId)
    }
}
