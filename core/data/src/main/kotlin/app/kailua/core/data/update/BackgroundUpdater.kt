package app.kailua.core.data.update

import android.content.Context
import app.kailua.core.data.AppScope
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.BoatSource
import app.kailua.core.domain.BoatState
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.LinkStatus
import app.kailua.core.domain.logs.AppLog
import app.kailua.core.domain.update.AppVisibility
import app.kailua.core.domain.update.Interrupted
import app.kailua.core.domain.update.Release
import app.kailua.core.domain.update.ReleaseRepository
import app.kailua.core.domain.update.UpdateProgress
import app.kailua.core.domain.update.Updater
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class BackgroundUpdater(
    private val marker: File,
    private val releases: ReleaseRepository,
    private val downloader: ApkDownloader,
    private val installer: ApkInstaller,
    private val boat: BoatSource,
    private val app: AppVisibility,
    private val scope: CoroutineScope,
    private val log: AppLog,
) : Updater {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        releases: ReleaseRepository,
        downloader: ApkDownloader,
        installer: ApkInstaller,
        boat: BoatSource,
        app: AppVisibility,
        @AppScope scope: CoroutineScope,
        log: AppLog,
    ) : this(File(context.noBackupFilesDir, "retomar-conexion"), releases, downloader, installer, boat, app, scope, log)

    private val _progress = MutableStateFlow<UpdateProgress>(UpdateProgress.Idle)
    override val progress: StateFlow<UpdateProgress> = _progress.asStateFlow()
    private val accepted = MutableStateFlow(false)
    private var job: Job? = null
    private var target: Release? = null

    @Volatile
    private var confirmation: (() -> Unit)? = null

    /** Si la descargada quedó sin instalar y mientras tanto salió otra, la reemplaza. */
    @Synchronized
    override fun download(release: Release) {
        val busyWith = target?.takeIf { job?.isActive == true }
        if (busyWith != null && (accepted.value || release.build <= busyWith.build)) return
        accepted.value = false
        start(release)
    }

    @Synchronized
    override fun install(release: Release) {
        accepted.value = true
        if (job?.isActive == true) {
            _progress.update { if (it is UpdateProgress.Downloading) it.copy(accepted = true) else it }
        } else {
            start(release)
        }
    }

    private fun start(release: Release) {
        val previous = job
        target = release
        _progress.value = UpdateProgress.Downloading(release, 0, accepted.value)
        job = scope.launch {
            previous?.cancelAndJoin() // escriben en la misma carpeta
            downloadAndInstall(if (accepted.value) newestFrom(release) else release)
        }
    }

    /**
     * Al reintentar, pudo haber salido otra, y la que falló ya no estar. Sin respuesta, se prueba con la
     * misma. La que baja sola no pasa por acá: se acaba de averiguar cuál es.
     */
    private suspend fun newestFrom(offered: Release): Release =
        releases.latest()?.takeIf { it.build > offered.build } ?: offered

    private suspend fun downloadAndInstall(release: Release) {
        try {
            val apk = downloader.download(release) { _progress.value = UpdateProgress.Downloading(release, it, accepted.value) }
            waitToInstall(release)
            _progress.value = UpdateProgress.Installing(release)
            log.event("Se instala el build ${release.build}")
            leaveMarker()
            installer.install(apk) { show ->
                confirmation = show
                _progress.value = UpdateProgress.WaitingForConfirmation(release)
            }
            _progress.value = UpdateProgress.Idle
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) { // Android rechaza de muchas formas, y ninguna puede cerrar la app
            marker.delete()
            log.error("No se pudo actualizar al build ${release.build}", e)
            _progress.value = UpdateProgress.Failed(release, e.message ?: "falló la conexión", accepted.value)
        } finally {
            confirmation = null
        }
    }

    override fun confirm() {
        confirmation?.invoke()
    }

    private fun leaveMarker() {
        val was = listOfNotNull(
            CONNECTED.takeIf { boat.session.value.link != LinkStatus.DISCONNECTED },
            VISIBLE.takeIf { app.isVisible() },
        )
        if (was.isNotEmpty()) marker.writeText(was.joinToString("\n"))
    }

    override fun interrupted(): Interrupted? {
        if (!marker.exists()) return null
        val was = marker.readLines()
        marker.delete()
        // Hasta la 0.8 la marca iba vacía, y solo si estaba conectada.
        return Interrupted(connected = was.isEmpty() || CONNECTED in was, visible = VISIBLE in was)
    }

    private enum class Whereabouts { ABOARD, NO_SIGNAL, DISCONNECTED }

    /** A bordo es que lleguen datos: un gateway puede aceptar la conexión y no mandar nada. */
    private fun BoatSession.whereabouts() = when {
        source != DataSource.LIVE || link == LinkStatus.DISCONNECTED -> Whereabouts.DISCONNECTED
        link == LinkStatus.CONNECTED && boat != BoatState(nowMs = boat.nowMs) -> Whereabouts.ABOARD
        else -> Whereabouts.NO_SIGNAL
    }

    /** Hacen falta las dos cosas a la vez: si entre el cartel y el sí se volvió a conectar, espera. */
    private suspend fun waitToInstall(release: Release) {
        combine(away(), accepted, ::Pair).first { (away, accepted) ->
            when {
                !away -> _progress.value = UpdateProgress.WaitingToLeaveBoat(release, accepted)
                !accepted -> _progress.value = UpdateProgress.Ready(release)
            }
            away && accepted
        }
    }

    /**
     * Si se está lejos del barco. Un corte de la WiFi en plena navegación no es haberse ido: recién
     * después de un rato largo sin datos. Si nunca hubo, o si se tocó Desconectar, es ya mismo.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun away(): Flow<Boolean> = flow {
        var wasAboard = false
        val away = boat.session
            .map { it.whereabouts() }
            .distinctUntilChanged() // cada reintento cambia el estado de la conexión, no esto
            .transformLatest { now ->
                if (now == Whereabouts.ABOARD) {
                    wasAboard = true
                    emit(false)
                } else {
                    if (wasAboard && now == Whereabouts.NO_SIGNAL) delay(AWAY_MS)
                    emit(true)
                }
            }
        emitAll(away)
    }

    companion object {
        const val AWAY_MS = 10 * 60_000L
        private const val CONNECTED = "conectada"
        private const val VISIBLE = "a la vista"
    }
}
