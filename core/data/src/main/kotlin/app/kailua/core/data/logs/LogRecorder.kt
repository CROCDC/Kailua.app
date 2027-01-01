package app.kailua.core.data.logs

import app.kailua.core.domain.BoatState
import app.kailua.core.domain.RawLine
import java.time.Instant

/**
 * La grabación de la conexión al barco: siempre una, y nunca dos. Empieza sola al conectar y
 * termina al cortar la conexión. No hay forma de dejar de grabar: lo que se puede es cortarla, que
 * cierra una y abre la siguiente sin que se escape una línea. Lo llaman desde varios hilos.
 */
internal class LogRecorder(private val logs: LogStore) {
    private var current: Recording? = null

    /** Lo que de verdad se está guardando: vacío si el equipo se quedó sin lugar. */
    val saved: Set<String>
        @Synchronized get() = current?.saved.orEmpty()

    /** Al conectar al barco: graba sin que nadie lo pida. */
    @Synchronized
    fun connect() {
        if (current == null) current = logs.record()
    }

    /** Al cortar la conexión, por lo que sea. */
    @Synchronized
    fun disconnect() {
        current?.close()
        current = null
    }

    /**
     * Cierra la grabación y abre otra. Las dos cosas de una vez: lo que llegue mientras tanto espera
     * y va a la nueva. Sin conexión al barco no hay nada que cortar.
     */
    @Synchronized
    fun cut() {
        if (current == null) return
        disconnect()
        connect()
    }

    @Synchronized
    fun append(line: RawLine) {
        current?.append(line)
    }

    @Synchronized
    fun append(time: Instant, boat: BoatState) {
        current?.append(time, boat)
    }
}
