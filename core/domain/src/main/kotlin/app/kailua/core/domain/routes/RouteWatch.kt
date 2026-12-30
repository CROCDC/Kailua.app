package app.kailua.core.domain.routes

import app.kailua.core.domain.logs.AppLog
import app.kailua.core.domain.river.RiverRepository
import app.kailua.core.domain.settings.SettingsRepository
import app.kailua.core.domain.trips.CurrentTrip
import app.kailua.core.domain.trips.Sample
import app.kailua.core.domain.trips.TripRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Lo avanzado en una derrota, con lo de la última media hora para saber a qué velocidad. */
data class RouteProgress(val doneMiles: Double = 0.0, private val recent: List<Pair<Long, Double>> = emptyList()) {

    fun on(route: Route, atMs: Long, sample: Sample): RouteProgress {
        val position = sample.position ?: return this
        if (atMs - (recent.lastOrNull()?.first ?: Long.MIN_VALUE / 2) < EVERY_MS) return this
        val done = route.advance(doneMiles, position)
        // Un salto no es velocidad: arrancó por la mitad o cortó camino.
        val history = if (done - doneMiles > JUMP_MILES) emptyList() else recent.dropWhile { atMs - it.first > WINDOW_MS }
        return RouteProgress(done, history + (atMs to done))
    }

    /** Null si es muy pronto para decirlo, o si casi no se avanza. */
    val madeGoodKnots: Double? get() {
        val (from, to) = (recent.firstOrNull() ?: return null) to recent.last()
        val elapsedMs = to.first - from.first
        if (elapsedMs < ENOUGH_MS) return null
        return ((to.second - from.second) * 3_600_000 / elapsedMs).takeIf { it >= MIN_KNOTS }
    }

    private companion object {
        const val EVERY_MS = 15_000L
        const val WINDOW_MS = 30 * 60_000L
        const val ENOUGH_MS = 10 * 60_000L
        const val MIN_KNOTS = 1.0
        const val JUMP_MILES = 1.0
    }
}

/**
 * Cómo va la derrota que se está siguiendo.
 *
 * @property knots la que se usa para calcular, y de dónde sale: [basis].
 */
data class Following(
    val route: Route,
    val doneMiles: Double,
    val knots: Double,
    val basis: SpeedBasis,
    val outlook: RouteOutlook,
    val weather: RouteForecastState,
)

/** Mientras se sigue una derrota: por dónde se va, qué viento viene, y que el pronóstico no quede viejo. */
@Singleton
class RouteWatch(
    private val routes: RouteRepository,
    private val forecasts: RouteForecastRepository,
    private val river: RiverRepository,
    private val trips: TripRepository,
    private val settings: SettingsRepository,
    private val log: AppLog,
    private val nowMs: () -> Long,
) {
    @Inject
    constructor(
        routes: RouteRepository,
        forecasts: RouteForecastRepository,
        river: RiverRepository,
        trips: TripRepository,
        settings: SettingsRepository,
        log: AppLog,
    ) : this(routes, forecasts, river, trips, settings, log, System::currentTimeMillis)

    private val _following = MutableStateFlow<Following?>(null)
    val following: StateFlow<Following?> = _following.asStateFlow()

    /**
     * Hasta que se cancele. Corre donde se graba la salida: si algo falla acá se anota y se reintenta, porque quedarse sin
     * pronóstico es un detalle y quedarse sin la grabación no.
     */
    suspend fun run(): Nothing {
        while (true) {
            try {
                watch()
            } catch (e: CancellationException) {
                throw e
            } catch (e: RuntimeException) {
                log.error("Falló el seguimiento de la derrota", e)
            }
            delay(RESTART_MS)
        }
    }

    private suspend fun watch() {
        try {
            routes.following.collectLatest { route ->
                _following.value = null
                if (route != null) follow(route)
            }
        } finally {
            _following.value = null
        }
    }

    private suspend fun follow(route: Route) = coroutineScope {
        launch { RouteFreshness(forecasts, river).keep(route, nowMs) }
        var progress = RouteProgress()
        var tripId: Long? = null
        var usedByHand: Double? = null
        combine(trips.current, forecasts.forecast(route.id), settings.settings.map { it.routeKnots }.distinctUntilChanged()) { trip, weather, byHand ->
            Triple(trip, weather, byHand)
        }.collect { (trip, weather, byHand) ->
            val last = trip?.last ?: return@collect
            if (trip.trip.id != tripId) {
                tripId = trip.trip.id
                progress = sailed(route, trip) // la app pudo haberse cerrado en el medio
            }
            // La salida cambia cada segundo; la cuenta, solo cuando se avanzó o cambió algo de lo que depende.
            val before = _following.value
            val advanced = progress.on(route, last.atMs, last)
            if (before != null && advanced === progress && before.weather == weather && byHand == usedByHand) return@collect
            progress = advanced
            usedByHand = byHand
            val madeGood = progress.madeGoodKnots
            val knots = madeGood ?: byHand
            val basis = if (madeGood != null) SpeedBasis.MADE_GOOD else SpeedBasis.BY_HAND
            val currents = RouteCurrents(weather.forecast?.currents.orEmpty(), river.state.value.report, last.atMs)
            _following.value = Following(
                route = route,
                doneMiles = progress.doneMiles,
                knots = knots,
                basis = basis,
                outlook = RouteOutlook.of(route, progress.doneMiles, last.atMs, knots, basis, weather.forecast, currents),
                weather = weather,
            )
        }
    }

    private suspend fun sailed(route: Route, trip: CurrentTrip): RouteProgress =
        trips.load(trip.trip.id)?.samples.orEmpty().fold(RouteProgress()) { progress, sample -> progress.on(route, sample.atMs, sample) }

    private companion object {
        const val RESTART_MS = 60_000L
    }
}
