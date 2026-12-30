package app.kailua.core.domain.update

import kotlinx.coroutines.flow.StateFlow

sealed interface UpdateProgress {
    data object Idle : UpdateProgress
    data class Downloading(val release: Release, val percent: Int) : UpdateProgress

    /** Descargada. Instalar reinicia la app, y navegando cortaría la grabación. */
    data class WaitingToLeaveBoat(val release: Release) : UpdateProgress
    data class Installing(val release: Release) : UpdateProgress
    data class Failed(val release: Release, val reason: String) : UpdateProgress
}

/** Baja la versión nueva y la instala, sin que haya que quedarse mirando. */
interface Updater {
    val progress: StateFlow<UpdateProgress>

    /** No hace nada si ya está en eso. */
    fun update(release: Release)

    /** Si la última actualización cortó la conexión, para retomarla. Se contesta una sola vez. */
    fun wasInterrupted(): Boolean
}
