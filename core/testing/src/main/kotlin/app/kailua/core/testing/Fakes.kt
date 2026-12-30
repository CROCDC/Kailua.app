package app.kailua.core.testing

import app.kailua.core.domain.BoatRepository
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.Connection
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
import app.kailua.core.domain.routes.ImportProblem
import app.kailua.core.domain.routes.ImportResult
import app.kailua.core.domain.routes.Route
import app.kailua.core.domain.routes.RouteForecast
import app.kailua.core.domain.routes.RouteForecastRepository
import app.kailua.core.domain.routes.RouteForecastState
import app.kailua.core.domain.routes.RouteRepository
import app.kailua.core.domain.settings.Settings
import app.kailua.core.domain.settings.SettingsRepository
import app.kailua.core.domain.trips.Engine
import app.kailua.core.domain.trips.CurrentTrip
import app.kailua.core.domain.trips.ExportedTrip
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.trips.TripEvent
import app.kailua.core.domain.trips.TripExport
import app.kailua.core.domain.trips.TripRecord
import app.kailua.core.domain.trips.TripRepository
import app.kailua.core.domain.trips.TripSummary
import app.kailua.core.domain.update.Interrupted
import app.kailua.core.domain.update.Release
import app.kailua.core.nmea.GeoPoint
import app.kailua.core.domain.update.UpdateProgress
import app.kailua.core.domain.update.Updater
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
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
    override suspend fun setRouteKnots(knots: Double) = settings.update { it.copy(routeKnots = knots) }
    override suspend fun setTideStation(station: TideStation) = settings.update { it.copy(tideStation = station) }
}

/** Contesta con lo que le pongan, y cuenta las veces que le piden. */
class FakeRiverRepository : RiverRepository {
    override val state = MutableStateFlow(RiverState())

    @Volatile
    var refreshes = 0

    override suspend fun refresh() {
        refreshes++
    }
}

class FakeUpdater : Updater {
    override val progress = MutableStateFlow<UpdateProgress>(UpdateProgress.Idle)
    val calls = CopyOnWriteArrayList<Release>()

    override fun update(release: Release) { calls += release }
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
    override suspend fun setEngine(engine: Engine?) { calls += engine?.label?.lowercase() ?: "sin motor" }
    override suspend fun addNote(text: String) { calls += "nota $text" }
    override suspend fun correctSails(tripId: Long, sails: Sails) {
        calls += "corregir $tripId: ${sails.label}"
        records.computeIfPresent(tripId) { _, it -> it.copy(events = listOf(TripEvent.SailsChanged(it.trip.startedMs, sails))) }
    }
    override suspend fun load(tripId: Long): TripRecord? = records[tripId]
    override suspend fun delete(tripId: Long) { calls += "borrar $tripId" }
    override suspend fun export(tripId: Long, format: TripExport): ExportedTrip {
        if (fails) throw IOException("falla pedida")
        return ExportedTrip("$tripId.${format.name}", "content://salidas/$tripId.${format.name}", format.mimeType)
    }
}

/** Guarda en memoria. [next] es lo que contesta al cargar un archivo. */
class FakeRouteRepository : RouteRepository {
    override val routes = MutableStateFlow(emptyList<Route>())
    override val following = MutableStateFlow<Route?>(null)
    val imported = CopyOnWriteArrayList<String>()

    @Volatile
    var next: ImportResult = ImportResult.Failed(ImportProblem.UNREADABLE)

    override suspend fun import(uri: String): ImportResult {
        imported += uri
        return next.also { result -> if (result is ImportResult.Loaded) routes.update { result.added + it } }
    }
    override suspend fun follow(routeId: Long) { following.value = routes.value.find { it.id == routeId } }
    override suspend fun stopFollowing() { following.value = null }
    override suspend fun delete(routeId: Long) = routes.update { all -> all.filterNot { it.id == routeId } }
}

/** [next] es lo que trae la próxima bajada, o null si no hay señal. */
class FakeRouteForecastRepository : RouteForecastRepository {
    val states = MutableStateFlow(emptyMap<Long, RouteForecastState>())
    val asked = CopyOnWriteArrayList<Long>()

    @Volatile
    var next: RouteForecast? = null

    override fun forecast(routeId: Long): Flow<RouteForecastState> = states.map { it[routeId] ?: RouteForecastState() }
    override suspend fun refresh(route: Route) {
        asked += route.id
        states.update { all ->
            val old = all[route.id] ?: RouteForecastState()
            all + (route.id to old.copy(forecast = next ?: old.forecast, failed = next == null))
        }
    }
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

    /** Como si no quedara lugar o el archivo no se pudiera leer. */
    @Volatile
    var fails = false

    override fun list(): List<LogFile> = files.toList()
    override fun delete(log: LogFile) { files -= log }
    override fun download(log: LogFile) {
        failIfAsked()
        downloaded += log
    }
    override fun import(uri: String): LogFile {
        failIfAsked()
        return LogFile("importado", 1, 1).also { files += it }
    }
    override fun shareUri(log: LogFile) = "content://registros/${log.name}"

    private fun failIfAsked() {
        if (fails) throw IOException("falla pedida")
    }
}
