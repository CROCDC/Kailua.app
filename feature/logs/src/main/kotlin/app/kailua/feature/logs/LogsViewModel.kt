package app.kailua.feature.logs

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.kailua.core.data.BoatRepository
import app.kailua.core.data.BoatSession
import app.kailua.core.data.Connection
import app.kailua.core.data.logs.Downloads
import app.kailua.core.data.logs.LogFile
import app.kailua.core.data.logs.LogStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

data class LogsState(val files: List<LogFile> = emptyList(), val message: String? = null)

@HiltViewModel
class LogsViewModel @Inject constructor(
    private val repository: BoatRepository,
    private val connection: Connection,
    private val store: LogStore,
    private val downloads: Downloads,
    private val resolver: ContentResolver,
) : ViewModel() {

    val session: StateFlow<BoatSession> = repository.session

    private val _state = MutableStateFlow(LogsState())
    val state: StateFlow<LogsState> = _state.asStateFlow()

    fun refresh() = run { previous -> previous }

    fun download(log: LogFile) = run {
        try {
            downloads.save(log.file)
            "Guardado en Descargas: ${log.name}"
        } catch (_: IOException) {
            "No se pudo guardar ${log.name}. ¿Queda lugar en el equipo?"
        }
    }

    fun delete(log: LogFile) = run {
        store.delete(log)
        "Borrado: ${log.name}"
    }

    fun import(uri: Uri) = run {
        try {
            val input = resolver.openInputStream(uri) ?: throw IOException("Sin contenido")
            "Importado: ${input.use { store.import(nameOf(uri), it) }.name}"
        } catch (_: IOException) {
            "No se pudo leer ese archivo."
        }
    }

    fun replay(log: LogFile) {
        repository.replay(log.file)
        connection.start()
    }

    fun stopReplay() = repository.stopReplay()

    private fun nameOf(uri: Uri): String =
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
            .orEmpty()

    /** Hace el trabajo fuera del hilo de la pantalla y vuelve a leer la lista. */
    private fun run(action: (previousMessage: String?) -> String?) {
        viewModelScope.launch {
            val previous = _state.value.message
            val next = withContext(Dispatchers.IO) {
                val message = action(previous)
                LogsState(store.list(), message)
            }
            _state.update { next }
        }
    }
}
