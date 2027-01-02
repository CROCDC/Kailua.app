package app.kailua.core.testing

import app.kailua.core.domain.BoatRepository
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.Connection
import app.kailua.core.domain.forecast.ForecastRepository
import app.kailua.core.domain.forecast.ForecastState
import app.kailua.core.domain.logs.AppLog
import app.kailua.core.domain.logs.AppLogRepository
import app.kailua.core.domain.logs.LogFile
import app.kailua.core.domain.logs.LogRepository
import app.kailua.core.domain.panel.PanelPlace
import app.kailua.core.domain.panel.PanelRepository
import app.kailua.core.domain.panel.PanelSettings
import app.kailua.core.domain.panel.PanelSize
import app.kailua.core.domain.river.RiverRepository
import app.kailua.core.domain.river.RiverState
import app.kailua.core.domain.river.TideStation
import app.kailua.core.domain.settings.Settings
import app.kailua.core.domain.settings.SettingsRepository
import app.kailua.core.domain.trips.ChartWatch
import app.kailua.core.domain.trips.Engine
import app.kailua.core.domain.trips.CurrentTrip
import app.kailua.core.domain.trips.ExportedTrip
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.trips.TripCorrection
import app.kailua.core.domain.trips.TripExport
import app.kailua.core.domain.trips.TripRecord
import app.kailua.core.domain.trips.TripRepository
import app.kailua.core.domain.trips.TripSummary
import app.kailua.core.domain.update.Interrupted
import app.kailua.core.domain.update.Release
import app.kailua.core.nmea.GeoPoint
import app.kailua.core.domain.update.UpdateProgress
import app.kailua.core.domain.update.Updater
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

/** Anota lo que le piden y muestra la sesión que le pongan. */
class FakeBoatRepository : BoatRepository {
    override val session = MutableStateFlow(BoatSession())
    val calls = CopyOnWriteArrayList<String>()

    override fun connect() { calls += "conectar" }
    override fun disconnect() { calls += "desconectar" }
    override fun replay(log: LogFile) { calls += "reproducir ${log.name}" }
    override fun stopReplay() { calls += "cortar" }
    override fun cutRecording() { calls += "cortar la grabación" }
}

class FakeConnection : Connection {
    val calls = CopyOnWriteArrayList<String>()

    override fun start() { calls += "encender" }
    override fun stop() { calls += "apagar" }
}

class FakeSettingsRepository : SettingsRepository {
    override val settings = MutableStateFlow(Settings())

    override suspend fun setGateway(host: String, port: Int) = settings.update { it.copy(host = host, port = port) }
    override suspend fun setSimulator(on: Boolean) = settings.update { it.copy(simulator = on) }
    override suspend fun setAlignment(degrees: Double) = settings.update { it.copy(alignmentDeg = degrees) }
    override suspend fun setNight(on: Boolean) = settings.update { it.copy(night = on) }
    override suspend fun setFullBrightness(on: Boolean) = settings.update { it.copy(fullBrightness = on) }
    override suspend fun setHeadsails(names: List<String>) = settings.update { it.copy(headsails = names) }
    override suspend fun setUsualSails(sails: Sails) = settings.update { it.copy(usualSails = sails) }
    override suspend fun setTideStation(station: TideStation) = settings.update { it.copy(tideStation = station) }
    override suspend fun setForecastKey(key: String) = settings.update { it.copy(forecastKey = key) }
}

/** Contesta con lo que le pongan, y cuenta las veces que le piden. */
class FakeRiverRepository : RiverRepository {
    override val state = MutableStateFlow(RiverState())

    @Volatile
    var loads = 0

    @Volatile
    var refreshes = 0

    /** Lo que pasa al bajar: lo que tarda, y lo que trae. */
    @Volatile
    var onRefresh: suspend () -> Unit = {}

    override suspend fun load() {
        loads++
    }

    override suspend fun refresh() {
        refreshes++
        onRefresh()
    }
}

/** Shows whatever it is given, and counts how many times it is asked. */
class FakeForecastRepository : ForecastRepository {
    override val state = MutableStateFlow(ForecastState())

    @Volatile
    var loads = 0

    @Volatile
    var refreshes = 0

    override suspend fun load() {
        loads++
    }

    override suspend fun refresh() {
        refreshes++
    }
}

class FakeUpdater : Updater {
    override val progress = MutableStateFlow<UpdateProgress>(UpdateProgress.Idle)
    val downloads = CopyOnWriteArrayList<Release>()
    val installs = CopyOnWriteArrayList<Release>()

    override fun download(release: Release) { downloads += release }
    override fun install(release: Release) { installs += release }
    var confirmations = 0
    override fun confirm() { confirmations++ }
    override fun interrupted(): Interrupted? = null
}

/** Anota lo que le piden. Lo que se muestra se le pone a mano. */
class FakeTripRepository : TripRepository {
    override val current = MutableStateFlow<CurrentTrip?>(null)
    override val finished = MutableStateFlow(emptyList<TripSummary>())
    override val berths = MutableStateFlow(emptyList<GeoPoint>())
    val records = mutableMapOf<Long, TripRecord>()
    val calls = CopyOnWriteArrayList<String>()

    @Volatile
    var fails = false

    /** Como un disco lleno. */
    @Volatile
    var broken = false

    override suspend fun start(agoMs: Long) {
        check(!broken) { "falla pedida" }
        calls += if (agoMs == 0L) "empezar" else "empezar hace ${agoMs / 1000} s"
    }
    override suspend fun finish() { calls += "terminar" }
    override suspend fun resumeLast() { calls += "seguir" }
    override suspend fun setSails(sails: Sails) { calls += sails.label }
    override suspend fun setEngine(engine: Engine?, powerPercent: Int?) {
        calls += (engine?.label?.lowercase() ?: "sin motor") + (powerPercent?.let { " al $it %" } ?: "")
    }
    override suspend fun addNote(text: String) { calls += "nota $text" }
    override suspend fun correct(tripId: Long, correction: TripCorrection): TripCorrection.Undo? {
        calls += "corregir $tripId"
        val record = records[tripId] ?: return null
        val corrected = correction.applyTo(record.trip, record.events)
        records[tripId] = record.copy(events = corrected)
        return TripCorrection.Undo(corrected, previous = record.events).takeIf { corrected != record.events }
    }
    override suspend fun load(tripId: Long): TripRecord? = records[tripId]
    override suspend fun delete(tripId: Long) { calls += "borrar $tripId" }
    override suspend fun export(tripId: Long, format: TripExport): ExportedTrip {
        if (fails) throw IOException("falla pedida")
        return ExportedTrip("$tripId.${format.name}", "content://salidas/$tripId.${format.name}", format.mimeType)
    }
}

/** Navionics, como si se lo estuviera mirando. */
class FakeChartWatch : ChartWatch {
    override val lastNavigatingMs = MutableStateFlow<Long?>(null)
}

class FakePanelRepository : PanelRepository {
    override val settings = MutableStateFlow(PanelSettings())

    override suspend fun setEnabled(on: Boolean) = settings.update { it.copy(enabled = on) }
    override suspend fun setSize(size: PanelSize) = settings.update { it.copy(size = size) }
    override suspend fun setOpacity(opacity: Float) = settings.update { it.copy(opacity = opacity) }
    override suspend fun setIndicator(id: String, shown: Boolean) =
        settings.update { it.copy(indicators = if (shown) it.indicators + id else it.indicators - id) }
    override suspend fun setPlace(place: PanelPlace, landscape: Boolean) =
        settings.update { if (landscape) it.copy(landscape = place) else it.copy(portrait = place) }
}

/** Guarda en memoria lo que se anota, y lo muestra como un solo archivo. */
class FakeAppLog : AppLog, AppLogRepository {
    override val changes = MutableStateFlow(0)
    val entries = CopyOnWriteArrayList<String>()
    val downloaded = CopyOnWriteArrayList<LogFile>()

    @Volatile
    var fails = false

    override fun event(text: String) {
        entries += text
        changes.update { it + 1 }
    }
    override fun error(text: String, cause: Throwable) = event("ERROR $text: $cause")
    override fun tail(): List<String> = entries.toList()
    override fun list(): List<LogFile> = if (entries.isEmpty()) emptyList() else listOf(LogFile("kailua-app.txt", 100, 1))
    override fun delete(log: LogFile) = entries.clear()
    override fun download(log: LogFile) {
        if (fails) throw IOException("falla pedida")
        downloaded += log
    }
    override fun shareUri(log: LogFile) = "content://app/${log.name}"
}

class FakeLogRepository(vararg logs: LogFile) : LogRepository {
    private val files = CopyOnWriteArrayList(logs.toList())
    val downloaded = CopyOnWriteArrayList<LogFile>()
    override val changes = MutableStateFlow(0)

    /** Como si no quedara lugar o el archivo no se pudiera leer. */
    @Volatile
    var fails = false

    /** Como si se estuvieran grabando: no se dejan borrar. */
    @Volatile
    var locked = false

    /**
     * Aparece o cambia uno, como al grabar o comprimir.
     *
     * @param tell lo que se está grabando crece sin avisar.
     */
    fun put(log: LogFile, tell: Boolean = true) {
        files.removeIf { it.name == log.name }
        files += log
        if (tell) changes.update { it + 1 }
    }

    override fun list(): List<LogFile> = files.sortedByDescending { it.modifiedMs }
    override fun delete(log: LogFile) {
        if (!locked && files.remove(log)) changes.update { it + 1 }
    }
    override fun download(log: LogFile) {
        failIfAsked()
        downloaded += log
    }
    override fun import(uri: String): LogFile {
        failIfAsked()
        return LogFile("importado", 1, 1).also(::put)
    }
    override fun shareUri(log: LogFile) = "content://registros/${log.name}"

    private fun failIfAsked() {
        if (fails) throw IOException("falla pedida")
    }
}
