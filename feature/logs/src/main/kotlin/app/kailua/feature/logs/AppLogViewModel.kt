package app.kailua.feature.logs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.kailua.core.domain.logs.AppLogRepository
import app.kailua.core.domain.logs.LogFile
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

/** @property lines lo último que se anotó, lo más nuevo al final. */
data class AppLogState(
    val lines: List<String> = emptyList(),
    val files: List<LogFile> = emptyList(),
    val message: String? = null,
)

@HiltViewModel
class AppLogViewModel @Inject constructor(private val logs: AppLogRepository) : ViewModel() {

    private data class Notice(val text: String? = null, val count: Int = 0)

    private val notice = MutableStateFlow(Notice())

    /** Se vuelve a leer con cada anotación, y después de cada acción. */
    val state: StateFlow<AppLogState> = combine(logs.changes, notice) { _, notice ->
        AppLogState(logs.tail(), logs.list(), notice.text)
    }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppLogState())

    fun download(log: LogFile) = act {
        try {
            logs.download(log)
            "Guardado en Descargas: ${log.name}"
        } catch (_: IOException) {
            "No se pudo guardar ${log.name}. ¿Queda lugar en el equipo?"
        }
    }

    fun delete(log: LogFile) = act {
        logs.delete(log)
        "Borrado: ${log.name}"
    }

    fun shareUri(log: LogFile): String = logs.shareUri(log)

    private fun act(action: () -> String) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) { action() }
            notice.value = Notice(text, notice.value.count + 1)
        }
    }
}
