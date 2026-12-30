package app.kailua.feature.logs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.kailua.core.domain.BoatRepository
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.logs.LogFile
import app.kailua.core.domain.logs.LogRepository
import app.kailua.core.domain.logs.ReplayLog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

data class LogsState(val files: List<LogFile> = emptyList(), val message: String? = null)

@HiltViewModel
class LogsViewModel @Inject constructor(
    private val boat: BoatRepository,
    private val logs: LogRepository,
    private val replayLog: ReplayLog,
) : ViewModel() {

    val session: StateFlow<BoatSession> = boat.session

    private val _state = MutableStateFlow(LogsState())
    val state: StateFlow<LogsState> = _state.asStateFlow()

    fun refresh() = update { _state.value.message }

    fun download(log: LogFile) = update {
        try {
            logs.download(log)
            "Guardado en Descargas: ${log.name}"
        } catch (_: IOException) {
            "No se pudo guardar ${log.name}. ¿Queda lugar en el equipo?"
        }
    }

    fun delete(log: LogFile) = update {
        logs.delete(log)
        "Borrado: ${log.name}"
    }

    fun import(uri: String) = update {
        try {
            "Importado: ${logs.import(uri).name}"
        } catch (_: IOException) {
            "No se pudo leer ese archivo."
        }
    }

    fun replay(log: LogFile) = replayLog(log)

    fun stopReplay() = boat.stopReplay()

    fun shareUri(log: LogFile): String = logs.shareUri(log)

    /** Hace el trabajo fuera del hilo de la pantalla y vuelve a leer la lista. */
    private fun update(action: () -> String?) {
        viewModelScope.launch {
            _state.value = withContext(Dispatchers.IO) {
                val message = action()
                LogsState(logs.list(), message)
            }
        }
    }
}
