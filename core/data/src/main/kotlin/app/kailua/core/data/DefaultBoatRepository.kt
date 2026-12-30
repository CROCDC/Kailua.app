package app.kailua.core.data

import app.kailua.core.data.logs.LogStore
import app.kailua.core.data.logs.Recording
import app.kailua.core.data.source.SourceConfig
import app.kailua.core.data.source.BoatSources
import app.kailua.core.domain.BoatRepository
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.RawLine
import app.kailua.core.domain.SourceEvent
import app.kailua.core.domain.logs.LogFile
import app.kailua.core.domain.settings.Settings
import app.kailua.core.domain.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class DefaultBoatRepository @Inject constructor(
    private val settings: SettingsRepository,
    private val sources: BoatSources,
    private val logs: LogStore,
    private val monotonic: MonotonicClock,
    private val wall: WallClock,
    @param:AppScope private val scope: CoroutineScope,
) : BoatRepository {
    private val _session = MutableStateFlow(BoatSession())
    override val session: StateFlow<BoatSession> = _session.asStateFlow()

    private val replaying = MutableStateFlow<File?>(null)
    private var job: Job? = null

    /** Si después cambian los ajustes, cambia de fuente. */
    @Synchronized
    override fun connect() {
        if (job?.isActive == true) return
        val previous = job
        job = scope.launch {
            previous?.join() // que la conexión anterior no pise el estado de esta
            combine(settings.settings.map { it.sourceConfig() }, replaying) { chosen, file ->
                file?.let(SourceConfig::Replay) ?: chosen
            }.distinctUntilChanged().collectLatest(::run)
        }
    }

    @Synchronized
    override fun disconnect() {
        job?.cancel()
        replaying.value = null
    }

    override fun replay(log: LogFile) {
        replaying.value = logs.file(log)
        connect()
    }

    override fun stopReplay() {
        replaying.value = null
    }

    private suspend fun run(config: SourceConfig) {
        val recording = if (config.dataSource == DataSource.LIVE) logs.record() else null
        _session.value = BoatSession(source = config.dataSource, nowMs = monotonic.nowMs(), recording = recording?.saved.orEmpty())
        try {
            coroutineScope {
                val clock = launch { keepTime() }
                val track = launch { recording?.let { keepTrack(it) } }
                sources.open(config).collect { event ->
                    val line = RawLine(wall.instant(), event.logText())
                    recording?.append(line)
                    _session.update { it.on(event, monotonic.nowMs(), line) }
                }
                clock.cancel()
                track.cancel()
            }
        } finally {
            recording?.close()
            _session.update { it.disconnected() }
        }
        stopReplay() // solo una reproducción termina sola
    }

    /** Sin esto, un dato quedaría congelado en pantalla cuando deja de llegar todo. */
    private suspend fun keepTime() = settings.settings.collectLatest { current ->
        while (true) {
            _session.update { it.tick(monotonic.nowMs(), current.alignmentDeg) }
            delay(TICK_MS)
        }
    }

    /**
     * Un renglón por segundo del reloj: esperar un segundo después de cada uno se atrasaría de a
     * poco hasta saltearse alguno. Si el equipo estuvo dormido, el hueco queda a la vista.
     */
    private suspend fun keepTrack(recording: Recording) {
        var next = monotonic.nowMs()
        while (true) {
            do next += TRACK_MS while (next <= monotonic.nowMs())
            while (monotonic.nowMs() < next) delay(next - monotonic.nowMs())
            recording.append(wall.instant(), _session.value.boat)
            _session.update { it.copy(recording = recording.saved) }
        }
    }

    private fun Settings.sourceConfig() = if (simulator) SourceConfig.Simulator else SourceConfig.Tcp(host, port)

    private fun SourceEvent.logText(): String = when (this) {
        is SourceEvent.Line -> text
        is SourceEvent.Closed -> "# Corte: ${cause.label}"
        SourceEvent.WaitingForWifi -> "# Esperando WiFi"
        SourceEvent.Connecting -> "# Conectando"
        SourceEvent.Connected -> "# Conectado"
    }

    private companion object {
        const val TICK_MS = 500L
        const val TRACK_MS = 1_000L
    }
}
