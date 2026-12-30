package app.kailua.feature.routes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.kailua.core.domain.BoatSource
import app.kailua.core.domain.river.RiverRepository
import app.kailua.core.domain.routes.Following
import app.kailua.core.domain.routes.ImportProblem
import app.kailua.core.domain.routes.ImportResult
import app.kailua.core.domain.routes.Route
import app.kailua.core.domain.routes.RouteCurrents
import app.kailua.core.domain.routes.RouteForecastRepository
import app.kailua.core.domain.routes.RouteFreshness
import app.kailua.core.domain.routes.RouteForecastState
import app.kailua.core.domain.routes.RouteOutlook
import app.kailua.core.domain.routes.RouteRepository
import app.kailua.core.domain.routes.RouteWatch
import app.kailua.core.domain.routes.SpeedBasis
import app.kailua.core.domain.routes.StartRoute
import app.kailua.core.domain.settings.SettingsRepository
import app.kailua.core.domain.trips.TripRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** @property onTrip hay una salida en curso: arrancar una derrota no empieza otra. */
data class RoutesState(val routes: List<Route> = emptyList(), val following: Route? = null, val onTrip: Boolean = false)

/**
 * Una derrota abierta, con el viento que viene.
 *
 * @property knots con qué velocidad se calculó, y de dónde sale: [basis].
 * @property hoursAhead dentro de cuántas horas se piensa salir. No cuenta si ya se la sigue.
 */
data class OpenedRouteState(
    val route: Route,
    val outlook: RouteOutlook,
    val weather: RouteForecastState,
    val nowMs: Long,
    val knots: Double,
    val basis: SpeedBasis,
    val isFollowed: Boolean,
    val hoursAhead: Int = 0,
)

/** Cómo salió cargar un archivo. */
data class ImportNotice(val title: String, val hint: String? = null, val failed: Boolean = false)

@HiltViewModel
class RoutesViewModel(
    private val repository: RouteRepository,
    private val startRoute: StartRoute,
    trips: TripRepository,
    private val forecasts: RouteForecastRepository,
    private val river: RiverRepository,
    private val watch: RouteWatch,
    private val settings: SettingsRepository,
    boat: BoatSource,
    private val clock: () -> Long,
) : ViewModel() {

    @Inject
    constructor(
        repository: RouteRepository,
        startRoute: StartRoute,
        trips: TripRepository,
        forecasts: RouteForecastRepository,
        river: RiverRepository,
        watch: RouteWatch,
        settings: SettingsRepository,
        boat: BoatSource,
    ) : this(repository, startRoute, trips, forecasts, river, watch, settings, boat, System::currentTimeMillis)

    private val freshness = RouteFreshness(forecasts, river)

    /** Null hasta que se lee del disco. */
    val state: StateFlow<RoutesState?> =
        combine(repository.routes, repository.following, trips.current.map { it != null }.distinctUntilChanged(), ::RoutesState)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _notice = MutableStateFlow<ImportNotice?>(null)
    val notice: StateFlow<ImportNotice?> = _notice.asStateFlow()

    fun import(uri: String) {
        close()
        viewModelScope.launch {
            _notice.value = ImportNotice("Cargando la derrota…")
            _notice.value = repository.import(uri).notice()
        }
    }

    fun start(routeId: Long) {
        _notice.value = null
        viewModelScope.launch { startRoute(routeId) }
    }

    /** La que se está siguiendo, para la tira de Navegar. */
    val following: StateFlow<Following?> = watch.following

    /** El viento real estimado de este momento, para comparar con el pronóstico. */
    val trueWindKnots: StateFlow<Double?> = boat.session.map { it.boat.tws?.value }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private data class Opening(val routeId: Long, val hoursAhead: Int = 0)

    private val opening = MutableStateFlow<Opening?>(null)

    private val minutes = flow {
        while (true) {
            emit(clock())
            delay(MINUTE_MS)
        }
    }

    /** La derrota abierta, o null si se está en la lista. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val opened: StateFlow<OpenedRouteState?> = opening.flatMapLatest { open ->
        if (open == null) return@flatMapLatest flowOf(null)
        combine(
            repository.routes.map { all -> all.find { it.id == open.routeId } },
            watch.following,
            forecasts.forecast(open.routeId),
            settings.settings.map { it.routeKnots }.distinctUntilChanged(),
            minutes,
        ) { route, following, weather, knots, nowMs ->
            route ?: return@combine null
            if (following?.route?.id == route.id) {
                return@combine OpenedRouteState(route, following.outlook, following.weather, nowMs, following.knots, following.basis, isFollowed = true)
            }
            val startMs = if (open.hoursAhead == 0) nowMs else (nowMs / HOUR_MS + open.hoursAhead) * HOUR_MS
            val currents = RouteCurrents(weather.forecast?.currents.orEmpty(), river.state.value.report, nowMs)
            val outlook = RouteOutlook.of(route, 0.0, startMs, knots, SpeedBasis.BY_HAND, weather.forecast, currents)
            OpenedRouteState(route, outlook, weather, nowMs, knots, SpeedBasis.BY_HAND, isFollowed = false, open.hoursAhead)
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun open(routeId: Long) {
        opening.value = Opening(routeId)
    }

    fun close() {
        opening.value = null
    }

    fun leaveIn(hours: Int) = opening.update { it?.copy(hoursAhead = hours.coerceIn(0, MAX_HOURS_AHEAD)) }

    fun setKnots(knots: Double) {
        viewModelScope.launch { settings.setRouteKnots(knots.coerceIn(MIN_KNOTS, MAX_KNOTS)) }
    }

    /** Mientras se la mira. */
    suspend fun keepFresh(route: Route): Nothing = freshness.keep(route, clock)

    fun refresh(route: Route) {
        viewModelScope.launch { freshness.refresh(route) }
    }

    fun stopFollowing() {
        viewModelScope.launch { repository.stopFollowing() }
    }

    fun delete(routeId: Long) {
        _notice.value = null
        viewModelScope.launch { repository.delete(routeId) }
    }

    companion object {
        private const val MINUTE_MS = 60_000L
        private const val HOUR_MS = 60 * MINUTE_MS

        /** El pronóstico que se baja llega a tres días. */
        const val MAX_HOURS_AHEAD = 36
        const val MIN_KNOTS = 1.0
        const val MAX_KNOTS = 12.0
    }
}

private fun ImportResult.notice(): ImportNotice = when (this) {
    is ImportResult.Loaded -> when {
        added.isEmpty() -> ImportNotice("Ya la tenías: ${known.names()}")
        added.size == 1 -> ImportNotice("Cargada: ${added.names()}")
        else -> ImportNotice("Cargadas ${added.size}: ${added.names()}")
    }
    is ImportResult.Failed -> when (problem) {
        ImportProblem.UNREADABLE -> ImportNotice("No se pudo leer el archivo", "Tiene que ser un GPX. Probá exportarlo de nuevo.", failed = true)
        ImportProblem.NO_ROUTE -> ImportNotice(
            "El archivo no trae una derrota",
            "Solo tiene puntos sueltos, sin un orden. En la otra app, exportá la ruta y no los puntos.",
            failed = true,
        )
        ImportProblem.BAD_POINT -> ImportNotice(
            "Un punto del archivo no tiene posición",
            "No se cargó nada, para no cambiarte la derrota. Probá exportarlo de nuevo.",
            failed = true,
        )
    }
}

private fun List<Route>.names() = joinToString(", ") { it.name }
