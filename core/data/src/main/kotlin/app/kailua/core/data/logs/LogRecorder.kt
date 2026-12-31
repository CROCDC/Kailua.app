package app.kailua.core.data.logs

import app.kailua.core.domain.BoatState
import app.kailua.core.domain.RawLine
import java.time.Instant

/**
 * La grabación de la conexión al barco: una sola a la vez. Empieza sola al conectar y termina al
 * cortar; en el medio se puede terminar a mano y empezar otra. Lo llaman desde varios hilos.
 */
internal class LogRecorder(private val logs: LogStore) {
    private var connected = false
    private var current: Recording? = null

    /**
     * @param files lo que de verdad se está guardando: vacío si el equipo se quedó sin lugar.
     * @param ended conectado al barco y sin grabar porque se terminó a mano.
     */
    data class Status(val files: Set<String> = emptySet(), val ended: Boolean = false)

    val status: Status
        @Synchronized get() = Status(current?.saved.orEmpty(), ended = connected && current == null)

    /** Al conectar al barco: graba sin que nadie lo pida. */
    @Synchronized
    fun connect() {
        connected = true
        start()
    }

    /** Al cortar la conexión, por lo que sea. */
    @Synchronized
    fun disconnect() {
        connected = false
        stop()
    }

    /** Sin conexión al barco no hay qué grabar, y si ya hay una grabación sigue esa. */
    @Synchronized
    fun start() {
        if (connected && current == null) current = logs.record()
    }

    @Synchronized
    fun stop() {
        current?.close()
        current = null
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
