package app.kailua.core.domain.update

import kotlinx.coroutines.flow.StateFlow

sealed interface UpdateProgress {
    /** Si ya se dijo que se instale. Hasta entonces baja sola, y no hay por qué molestar contando cómo viene. */
    val accepted: Boolean

    data object Idle : UpdateProgress {
        override val accepted = false
    }

    data class Downloading(val release: Release, val percent: Int, override val accepted: Boolean = false) : UpdateProgress

    /** Descargada. Instalar reinicia la app, y navegando cortaría la grabación. */
    data class WaitingToLeaveBoat(val release: Release, override val accepted: Boolean = false) : UpdateProgress

    /** Descargada y sin el barco: solo falta que digan que se instale. */
    data class Ready(val release: Release) : UpdateProgress {
        override val accepted = false
    }

    data class Installing(val release: Release) : UpdateProgress {
        override val accepted = true
    }

    /** Android quiere que se confirme en su pantalla, que pudo no aparecer si la app estaba atrás. */
    data class WaitingForConfirmation(val release: Release) : UpdateProgress {
        override val accepted = true
    }

    data class Failed(val release: Release, val reason: String, override val accepted: Boolean = false) : UpdateProgress
}

/** Cómo estaba la app cuando la actualización la cerró, para dejarla igual. */
data class Interrupted(val connected: Boolean, val visible: Boolean)

fun interface AppVisibility {
    fun isVisible(): Boolean
}

/** Baja la versión nueva sola, y la instala cuando se le dice, sin que haya que quedarse mirando. */
interface Updater {
    val progress: StateFlow<UpdateProgress>

    /** La deja lista para instalar. No hace nada si ya está en eso, o si ya la tiene. */
    fun download(release: Release)

    /** Que se instale en cuanto se pueda. Si todavía no está descargada, la baja antes. */
    fun install(release: Release)

    /** Vuelve a mostrar la confirmación de Android, si es lo que falta. */
    fun confirm()

    /** Lo que cortó la última actualización, o null si nada. Se contesta una sola vez. */
    fun interrupted(): Interrupted?
}
