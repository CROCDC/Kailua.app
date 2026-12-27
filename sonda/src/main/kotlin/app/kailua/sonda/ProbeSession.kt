package app.kailua.sonda

import app.kailua.sonda.link.LinkEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.io.Writer

/** La prueba en curso: única fuente de verdad para la pantalla, el panel y la notificación. */
class ProbeSession(
    private val scope: CoroutineScope,
    private val clock: () -> Long,
) {
    private val _state = MutableStateFlow(ProbeState())
    val state: StateFlow<ProbeState> = _state.asStateFlow()

    /** El NMEA crudo de la última prueba, con el milisegundo de llegada delante de cada línea. */
    var rawFile: File? = null
        private set

    private var job: Job? = null

    fun start(events: Flow<LinkEvent>, raw: File) {
        if (job?.isActive == true) return
        val previous = job
        rawFile = raw
        job = scope.launch {
            previous?.join() // que la prueba anterior no pise el estado de esta
            _state.value = ProbeState.started(clock())
            try {
                run(events, raw)
            } finally {
                _state.update { it.stopped(clock()) }
            }
        }
    }

    fun mark() = _state.update { if (it.running) it.mark(clock()) else it }

    fun stop() {
        job?.cancel()
    }

    private suspend fun run(events: Flow<LinkEvent>, raw: File) = coroutineScope {
        launch {
            while (true) {
                delay(TICK_MS)
                _state.update { it.tick(clock()) }
            }
        }
        raw.bufferedWriter().use { writer ->
            events.collect { event ->
                val now = clock()
                if (event is LinkEvent.Line) writer.save(now, event.text)
                _state.update { it.on(event, now) }
            }
        }
    }

    private fun Writer.save(nowMs: Long, line: String) {
        try {
            write("$nowMs $line\n")
            flush()
        } catch (_: IOException) {
            // Sin lugar en el disco se pierde el crudo, no la prueba.
        }
    }

    private companion object {
        const val TICK_MS = 500L
    }
}
