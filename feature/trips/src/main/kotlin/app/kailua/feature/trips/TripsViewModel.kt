package app.kailua.feature.trips

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.kailua.core.domain.BoatSource
import app.kailua.core.domain.settings.SettingsRepository
import app.kailua.core.domain.trips.Engine
import app.kailua.core.domain.trips.CurrentTrip
import app.kailua.core.domain.trips.ExportedTrip
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.trips.TripAdvice
import app.kailua.core.domain.trips.TripAnalysis
import app.kailua.core.domain.trips.TripExport
import app.kailua.core.domain.trips.TripGuide
import app.kailua.core.domain.trips.TripRepository
import app.kailua.core.domain.trips.TripSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

/** @property nowMs hora del equipo, para contar lo que va de la salida. */
data class TripsState(
    val current: CurrentTrip? = null,
    val finished: List<TripSummary> = emptyList(),
    val headsails: List<String> = emptyList(),
    val nowMs: Long = 0,
) {
    /** Mientras se puede haber terminado sin querer. */
    val canResume: Boolean
        get() = current == null && finished.maxOfOrNull { it.trip.endedMs ?: 0 }?.let { nowMs - it < RESUMABLE_MS } == true

    private companion object {
        const val RESUMABLE_MS = 30 * 60_000L
    }
}

/** La salida que se está mirando. @property analysis null mientras se calcula. */
data class OpenTrip(val id: Long, val analysis: TripAnalysis? = null)

/**
 * Cómo va el archivo pedido de una salida.
 *
 * @property ready listo para compartir. Se borra al mostrarlo.
 */
data class TripExporting(val tripId: Long, val message: String, val ready: ExportedTrip? = null)

@HiltViewModel
class TripsViewModel @Inject constructor(
    boat: BoatSource,
    settings: SettingsRepository,
    private val trips: TripRepository,
    private val guide: TripGuide,
) : ViewModel() {
    private val appSettings = settings.settings

    /** Null hasta que se lee del disco. La sesión del barco le pone el ritmo al reloj. */
    val state: StateFlow<TripsState?> =
        combine(trips.current, trips.finished, appSettings, boat.session) { current, finished, settings, _ ->
            TripsState(current, finished, settings.headsails, System.currentTimeMillis())
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val advice: StateFlow<TripAdvice?> = guide.advice

    private val _open = MutableStateFlow<OpenTrip?>(null)
    val open: StateFlow<OpenTrip?> = _open.asStateFlow()

    private val _exporting = MutableStateFlow<TripExporting?>(null)
    val exporting: StateFlow<TripExporting?> = _exporting.asStateFlow()

    fun start() = act { start() }
    fun finish() = act { finish() }
    fun resumeLast() = act { resumeLast() }
    fun setSails(sails: Sails) = act { setSails(sails) }
    fun setEngine(engine: Engine?) = act { setEngine(engine) }
    fun addNote(text: String) = act { addNote(text) }

    private fun act(action: suspend TripRepository.() -> Unit) {
        viewModelScope.launch { trips.action() }
    }

    fun accept(advice: TripAdvice) {
        viewModelScope.launch { guide.accept(advice) }
    }

    fun acceptOther(advice: TripAdvice) {
        viewModelScope.launch { guide.accept(advice, other = true) }
    }

    fun reject(advice: TripAdvice) {
        viewModelScope.launch { guide.reject(advice) }
    }

    fun open(tripId: Long) {
        _open.value = OpenTrip(tripId)
        viewModelScope.launch { analyze(tripId) }
    }

    private suspend fun analyze(tripId: Long) {
        val alignment = appSettings.first().alignmentDeg
        val analysis = withContext(Dispatchers.Default) { trips.load(tripId)?.let { TripAnalysis(it, alignment) } }
        _open.update { if (it?.id == tripId) analysis?.let { ready -> it.copy(analysis = ready) } else it }
    }

    fun correctSails(tripId: Long, sails: Sails) {
        viewModelScope.launch {
            trips.correctSails(tripId, sails)
            analyze(tripId)
        }
    }

    fun close() {
        _open.value = null
    }

    fun delete(tripId: Long) {
        close()
        act { delete(tripId) }
    }

    fun export(tripId: Long, format: TripExport) {
        viewModelScope.launch {
            _exporting.value = TripExporting(tripId, "Armando el archivo…")
            _exporting.value = try {
                val file = trips.export(tripId, format)
                TripExporting(tripId, "Guardado en Descargas: ${file.name}", file)
            } catch (_: IOException) {
                TripExporting(tripId, "No se pudo armar el archivo. ¿Queda lugar en el equipo?")
            }
        }
    }

    fun exportShown() = _exporting.update { it?.copy(ready = null) }
}
