package app.kailua.core.data.update

import android.content.Context
import app.kailua.core.data.AppScope
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.BoatSource
import app.kailua.core.domain.BoatState
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.LinkStatus
import app.kailua.core.domain.logs.AppLog
import app.kailua.core.domain.update.Release
import app.kailua.core.domain.update.UpdateProgress
import app.kailua.core.domain.update.Updater
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class BackgroundUpdater(
    private val marker: File,
    private val downloader: ApkDownloader,
    private val installer: ApkInstaller,
    private val boat: BoatSource,
    private val scope: CoroutineScope,
    private val log: AppLog,
) : Updater {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        downloader: ApkDownloader,
        installer: ApkInstaller,
        boat: BoatSource,
        @AppScope scope: CoroutineScope,
        log: AppLog,
    ) : this(File(context.noBackupFilesDir, "retomar-conexion"), downloader, installer, boat, scope, log)

    private val _progress = MutableStateFlow<UpdateProgress>(UpdateProgress.Idle)
    override val progress: StateFlow<UpdateProgress> = _progress.asStateFlow()
    private var job: Job? = null

    @Synchronized
    override fun update(release: Release) {
        if (job?.isActive == true) return
        _progress.value = UpdateProgress.Downloading(release, 0)
        job = scope.launch {
            try {
                val apk = downloader.download(release) { _progress.value = UpdateProgress.Downloading(release, it) }
                _progress.value = UpdateProgress.WaitingToLeaveBoat(release)
                waitToLeaveBoat()
                _progress.value = UpdateProgress.Installing(release)
                log.event("Se instala el build ${release.build}")
                if (boat.session.value.link != LinkStatus.DISCONNECTED) marker.createNewFile()
                installer.install(apk)
                _progress.value = UpdateProgress.Idle
            } catch (e: IOException) {
                marker.delete()
                log.error("No se pudo actualizar al build ${release.build}", e)
                _progress.value = UpdateProgress.Failed(release, e.message ?: "falló la conexión")
            }
        }
    }

    override fun wasInterrupted(): Boolean = marker.delete()

    private enum class Whereabouts { ABOARD, NO_SIGNAL, DISCONNECTED }

    /** A bordo es que lleguen datos: un gateway puede aceptar la conexión y no mandar nada. */
    private fun BoatSession.whereabouts() = when {
        source != DataSource.LIVE || link == LinkStatus.DISCONNECTED -> Whereabouts.DISCONNECTED
        link == LinkStatus.CONNECTED && boat != BoatState(nowMs = boat.nowMs) -> Whereabouts.ABOARD
        else -> Whereabouts.NO_SIGNAL
    }

    /**
     * Un corte de la WiFi en plena navegación no es haberse ido: recién después de un rato largo
     * sin datos. Si nunca hubo, o si se tocó Desconectar, es ya mismo.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun waitToLeaveBoat() {
        var wasAboard = false
        boat.session
            .map { it.whereabouts() }
            .distinctUntilChanged() // cada reintento cambia el estado de la conexión, no esto
            .transformLatest { now ->
                if (now == Whereabouts.ABOARD) {
                    wasAboard = true
                } else {
                    if (wasAboard && now == Whereabouts.NO_SIGNAL) delay(AWAY_MS)
                    emit(Unit)
                }
            }
            .first()
    }

    companion object {
        const val AWAY_MS = 10 * 60_000L
    }
}
