package app.kailua.feature.routes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.kailua.core.domain.routes.ImportProblem
import app.kailua.core.domain.routes.ImportResult
import app.kailua.core.domain.routes.Route
import app.kailua.core.domain.routes.RouteRepository
import app.kailua.core.domain.routes.StartRoute
import app.kailua.core.domain.trips.TripRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** @property onTrip hay una salida en curso: arrancar una derrota no empieza otra. */
data class RoutesState(val routes: List<Route> = emptyList(), val following: Route? = null, val onTrip: Boolean = false)

/** Cómo salió cargar un archivo. */
data class ImportNotice(val title: String, val hint: String? = null, val failed: Boolean = false)

@HiltViewModel
class RoutesViewModel @Inject constructor(
    private val repository: RouteRepository,
    private val startRoute: StartRoute,
    trips: TripRepository,
) : ViewModel() {

    /** Null hasta que se lee del disco. */
    val state: StateFlow<RoutesState?> =
        combine(repository.routes, repository.following, trips.current.map { it != null }.distinctUntilChanged(), ::RoutesState)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _notice = MutableStateFlow<ImportNotice?>(null)
    val notice: StateFlow<ImportNotice?> = _notice.asStateFlow()

    fun import(uri: String) {
        viewModelScope.launch {
            _notice.value = ImportNotice("Cargando la derrota…")
            _notice.value = repository.import(uri).notice()
        }
    }

    fun start(routeId: Long) {
        _notice.value = null
        viewModelScope.launch { startRoute(routeId) }
    }

    fun stopFollowing() {
        viewModelScope.launch { repository.stopFollowing() }
    }

    fun delete(routeId: Long) {
        _notice.value = null
        viewModelScope.launch { repository.delete(routeId) }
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
