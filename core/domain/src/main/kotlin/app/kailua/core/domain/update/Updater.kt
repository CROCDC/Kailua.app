package app.kailua.core.domain.update

import kotlinx.coroutines.flow.StateFlow

sealed interface UpdateProgress {
    data object Idle : UpdateProgress
    data class Downloading(val release: Release, val percent: Int) : UpdateProgress

    /** Descargada. Instalar reinicia la app, y navegando cortaría la grabación. */
    data class WaitingToLeaveBoat(val release: Release) : UpdateProgress
    data class Installing(val release: Release) : UpdateProgress

    /** Android quiere que se confirme en su pantalla, que pudo no aparecer si la app estaba atrás. */
    data class WaitingForConfirmation(val release: Release) : UpdateProgress
    data class Failed(val release: Release, val reason: String) : UpdateProgress
}

/** Cómo estaba la app cuando la actualización la cerró, para dejarla igual. */
data class Interrupted(val connected: Boolean, val visible: Boolean)

fun interface AppVisibility {
    fun isVisible(): Boolean
}

/** Baja la versión nueva y la instala, sin que haya que quedarse mirando. */
interface Updater {
    val progress: StateFlow<UpdateProgress>

    /** No hace nada si ya está en eso. */
    fun update(release: Release)

    /** Vuelve a mostrar la confirmación de Android, si es lo que falta. */
    fun confirm()

    /** Lo que cortó la última actualización, o null si nada. Se contesta una sola vez. */
    fun interrupted(): Interrupted?
}
