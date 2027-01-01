package app.kailua.feature.logs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.kailua.core.domain.BoatRepository
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.logs.LogRecording
import app.kailua.core.domain.logs.LogRepository
import app.kailua.core.domain.logs.ReplayLog
import app.kailua.core.domain.logs.recordings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

data class LogsState(val recordings: List<LogRecording> = emptyList(), val message: String? = null)

@HiltViewModel
class LogsViewModel @Inject constructor(
    private val boat: BoatRepository,
    private val logs: LogRepository,
    private val replayLog: ReplayLog,
) : ViewModel() {

    val session: StateFlow<BoatSession> = boat.session

    private val _state = MutableStateFlow(LogsState())
    val state: StateFlow<LogsState> = _state.asStateFlow()

    /** De a una lectura por vez: la que termina última es también la más nueva. */
    private val reading = Mutex()

    init {
        // Al entrar, y cada vez que algo se graba, se comprime o se borra, aunque no sea desde acá.
        viewModelScope.launch { logs.changes.collect { refresh() } }
    }

    /** Vuelve a leer lo guardado. Lo que se graba crece sin avisar. */
    fun refresh() {
        viewModelScope.launch { read { it } }
    }

    /** Los dos archivos de la grabación. */
    fun download(recording: LogRecording) = act {
        try {
            recording.files.forEach(logs::download)
            "Guardado en Descargas: ${recording.files.names()}"
        } catch (_: IOException) {
            "No se pudo guardar ${recording.files.names()}. ¿Queda lugar en el equipo?"
        }
    }

    /** La grabación entera. Lo dice solo si de verdad ya no está. */
    fun delete(recording: LogRecording) = act {
        recording.files.forEach(logs::delete)
        when {
            logs.list().recordings().none { it.id == recording.id } -> "Borrado: ${recording.files.names()}"
            recording.isIn(session.value.recording) -> "Se está grabando: para borrarla, primero hay que terminarla y empezar otra."
            else -> "No se pudo borrar ${recording.files.names()}."
        }
    }

    fun import(uri: String) = act {
        try {
            "Importado: ${logs.import(uri).name}"
        } catch (_: IOException) {
            "No se pudo leer ese archivo."
        }
    }

    /** La que estaba queda cerrada, y se sigue grabando en otra: nunca se deja de grabar. */
    fun cutRecording() = act {
        boat.cutRecording()
        "Grabación terminada: ya se puede borrar. Se sigue grabando en una nueva."
    }

    fun replay(recording: LogRecording) {
        recording.nmea?.let { replayLog(it) }
    }

    fun stopReplay() = boat.stopReplay()

    fun shareUris(recording: LogRecording): List<String> = recording.files.map(logs::shareUri)

    /** Hace el trabajo fuera del hilo de la pantalla, vuelve a leer la lista y cuenta cómo salió. */
    private fun act(action: () -> String?) {
        viewModelScope.launch {
            val message = withContext(Dispatchers.IO) { action() }
            read { message }
        }
    }

    private suspend fun read(message: (String?) -> String?) = reading.withLock {
        val recordings = withContext(Dispatchers.IO) { logs.list().recordings() }
        _state.update { LogsState(recordings, message(it.message)) }
    }
}
