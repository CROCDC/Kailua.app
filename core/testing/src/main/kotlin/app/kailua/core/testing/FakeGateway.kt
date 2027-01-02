package app.kailua.core.testing

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Un gateway de mentira en este mismo equipo: acepta conexiones y manda lo que se le pida. */
class FakeGateway : AutoCloseable {
    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val clients = LinkedBlockingQueue<Socket>()

    /** Todos, también los ya entregados: a un socket que nadie guarda lo cierra el recolector de basura, y parece un corte. */
    private val accepted = CopyOnWriteArrayList<Socket>()

    val host: String = "127.0.0.1"
    val port: Int = server.localPort

    init {
        thread(isDaemon = true) {
            while (!server.isClosed) runCatching { clients.put(server.accept().also(accepted::add)) }
        }
    }

    fun awaitClient(): Socket = checkNotNull(clients.poll(5, TimeUnit.SECONDS)) { "No se conectó nadie" }

    override fun close() {
        server.close()
        accepted.forEach { it.close() }
    }
}

fun Socket.sendLines(vararg lines: String) {
    getOutputStream().write(lines.joinToString("") { "$it\r\n" }.toByteArray())
    getOutputStream().flush()
}

const val WIND = "\$WIMWV,45,R,6.2,M,A*0B"
const val WIND_PORT = "\$WIMWV,315,R,6.2,M,A*3D"
const val CALM = "\$WIMWV,206,R,0.0,M,A*3A"
const val FIX = "\$GNRMC,150000.00,A,3440.500,S,05755.250,W,5.0,90.0,261226,,,A*77"
const val NO_FIX = "\$GNRMC,150000.00,V,,,,,,,261226,,,N*64"
