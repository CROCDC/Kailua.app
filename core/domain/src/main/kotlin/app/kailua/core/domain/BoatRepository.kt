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
     * Cierra lo que se está grabando y empieza otra grabación en el acto, sin perder una línea: lo
     * cerrado ya se puede borrar. Con datos del barco se graba siempre; no hay forma de dejar de
     * grabar. Sin conexión al barco no hace nada. Bloquea: llamar fuera del hilo de la pantalla.
     */
    fun cutRecording()
}
