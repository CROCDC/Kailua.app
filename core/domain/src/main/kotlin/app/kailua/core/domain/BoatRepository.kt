package app.kailua.core.domain

import app.kailua.core.domain.logs.LogFile
import kotlinx.coroutines.flow.StateFlow

/** Lo que se sabe del barco. Es lo único que necesita un módulo que solo muestra datos. */
interface BoatSource {
    val session: StateFlow<BoatSession>
}

/** Dueño de la única conexión. */
interface BoatRepository : BoatSource {
    /** Se conecta a la fuente elegida en los ajustes. No hace nada si ya está. */
    fun connect()
    fun disconnect()

    /** Reproduce un registro y al terminar vuelve a la fuente elegida. */
    fun replay(log: LogFile)
    fun stopReplay()

    /**
     * Cierra lo que se está grabando. No se vuelve a grabar hasta [startRecording] o hasta la próxima
     * conexión, que siempre empieza grabando. Bloquea: llamar fuera del hilo de la pantalla.
     */
    fun stopRecording()

    /** Empieza una grabación nueva. No hace nada sin conexión al barco, o si ya hay una. Bloquea. */
    fun startRecording()
}
