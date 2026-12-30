package app.kailua.core.data

import app.kailua.core.domain.CloseCause
import app.kailua.core.domain.SourceEvent
import app.kailua.core.data.source.TcpSource
import app.kailua.core.data.source.TcpTimings
import app.kailua.core.testing.FIX
import app.kailua.core.testing.FakeGateway
import app.kailua.core.testing.WIND
import app.kailua.core.testing.sendLines
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketAddress
import java.net.SocketTimeoutException
import javax.net.SocketFactory

class TcpSourceTest {

    private val fast = TcpTimings(connectTimeoutMs = 2_000, silenceTimeoutMs = 300, firstRetryMs = 10, maxRetryMs = 40)
    private val sockets: Flow<SocketFactory?> = flowOf(SocketFactory.getDefault())

    private fun FakeGateway.link(from: Flow<SocketFactory?> = sockets, timings: TcpTimings = fast) =
        TcpSource(from, host, port, timings)

    /** Junta los eventos mientras el test maneja el gateway. */
    private fun probing(link: TcpSource, test: suspend CoroutineScope.(Channel<SourceEvent>) -> Unit) = runBlocking {
        withTimeout(10_000) {
            val events = Channel<SourceEvent>(Channel.UNLIMITED)
            // En otro hilo: el test bloquea el suyo esperando al gateway.
            val job = launch(Dispatchers.IO) { link.events().collect(events::send) }
            test(events)
            job.cancel()
        }
    }

    private suspend fun Channel<SourceEvent>.expect(vararg expected: SourceEvent) =
        expected.forEach { assertEquals(it, receive()) }

    @Test
    fun `entrega cada linea y se reconecta cuando el gateway corta`() = FakeGateway().use { gateway ->
        probing(gateway.link()) { events ->
            gateway.awaitClient().run {
                sendLines(WIND, FIX)
                close()
            }
            events.expect(
                SourceEvent.Connecting,
                SourceEvent.Connected,
                SourceEvent.Line(WIND),
                SourceEvent.Line(FIX),
                SourceEvent.Closed(CloseCause.CLOSED_BY_GATEWAY, 10),
                SourceEvent.Connecting,
                SourceEvent.Connected,
            )
        }
    }

    @Test
    fun `un socket mudo se da por muerto, y la espera crece hasta el tope`() = FakeGateway().use { gateway ->
        probing(gateway.link(timings = fast.copy(silenceTimeoutMs = 50))) { events ->
            listOf(10L, 20L, 40L, 40L).forEach { wait ->
                events.expect(SourceEvent.Connecting, SourceEvent.Connected, SourceEvent.Closed(CloseCause.SILENT, wait))
            }
        }
    }

    @Test
    fun `los datos devuelven la espera al minimo`() = FakeGateway().use { gateway ->
        probing(gateway.link(timings = fast.copy(silenceTimeoutMs = 100))) { events ->
            events.expect(SourceEvent.Connecting, SourceEvent.Connected, SourceEvent.Closed(CloseCause.SILENT, 10))
            gateway.awaitClient()
            gateway.awaitClient().sendLines(WIND)
            events.expect(
                SourceEvent.Connecting,
                SourceEvent.Connected,
                SourceEvent.Line(WIND),
                SourceEvent.Closed(CloseCause.SILENT, 10),
            )
        }
    }

    @Test
    fun `puerto cerrado es una conexion rechazada`() {
        // Sin FakeGateway: con un hilo en accept(), el puerto sigue abierto un instante tras el close().
        val port = ServerSocket(0).use { it.localPort }
        probing(TcpSource(sockets, "127.0.0.1", port, fast)) { events ->
            events.expect(SourceEvent.Connecting, SourceEvent.Closed(CloseCause.REFUSED, 10))
        }
    }

    @Test
    fun `cada falla al conectar tiene su causa`() {
        mapOf(
            SocketTimeoutException() to CloseCause.CONNECT_TIMEOUT,
            ConnectException("Network is unreachable") to CloseCause.UNREACHABLE,
            ConnectException() to CloseCause.UNREACHABLE,
            IOException("sin red") to CloseCause.UNREACHABLE,
        ).forEach { (failure, cause) ->
            probing(TcpSource(flowOf(FailingSockets(failure)), "127.0.0.1", 1, fast)) { events ->
                events.expect(SourceEvent.Connecting, SourceEvent.Closed(cause, 10))
            }
        }
    }

    @Test
    fun `un corte brusco no es un cierre ordenado`() = FakeGateway().use { gateway ->
        probing(gateway.link()) { events ->
            val client = gateway.awaitClient()
            events.expect(SourceEvent.Connecting, SourceEvent.Connected) // antes sería una falla al conectar
            client.setSoLinger(true, 0) // RST en vez de FIN
            client.close()
            events.expect(SourceEvent.Closed(CloseCause.BROKEN, 10))
        }
    }

    @Test
    fun `sin wifi espera, y al perderla suelta la conexion`() = FakeGateway().use { gateway ->
        val wifi = MutableStateFlow<SocketFactory?>(null)
        probing(gateway.link(from = wifi, timings = fast.copy(silenceTimeoutMs = 5_000))) { events ->
            events.expect(SourceEvent.WaitingForWifi)
            wifi.value = SocketFactory.getDefault()
            val client = gateway.awaitClient()
            events.expect(SourceEvent.Connecting, SourceEvent.Connected)
            wifi.value = null
            events.expect(SourceEvent.WaitingForWifi)
            assertEquals("el gateway tiene que ver el cierre", -1, client.getInputStream().read())
        }
    }

    @Test
    fun `cancelar cierra el socket aunque la lectura este bloqueada, y nunca se escribio nada`() =
        FakeGateway().use { gateway ->
            lateinit var client: Socket
            probing(gateway.link(timings = fast.copy(silenceTimeoutMs = 60_000))) { events ->
                client = gateway.awaitClient()
                events.expect(SourceEvent.Connecting, SourceEvent.Connected)
            }
            assertEquals(-1, client.getInputStream().read())
        }

    private class FailingSockets(private val failure: IOException) : SocketFactory() {
        override fun createSocket(): Socket = object : Socket() {
            override fun connect(endpoint: SocketAddress?, timeout: Int) = throw failure
        }
        override fun createSocket(host: String?, port: Int) = createSocket()
        override fun createSocket(host: String?, port: Int, local: InetAddress?, localPort: Int) = createSocket()
        override fun createSocket(host: InetAddress?, port: Int) = createSocket()
        override fun createSocket(host: InetAddress?, port: Int, local: InetAddress?, localPort: Int) = createSocket()
    }
}
