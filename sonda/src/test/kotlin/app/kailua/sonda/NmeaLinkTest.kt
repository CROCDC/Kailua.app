package app.kailua.sonda

import app.kailua.sonda.link.CloseCause
import app.kailua.sonda.link.LinkEvent
import app.kailua.sonda.link.LinkTimings
import app.kailua.sonda.link.NmeaLink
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

class NmeaLinkTest {

    private val fast = LinkTimings(connectTimeoutMs = 2_000, silenceTimeoutMs = 300, firstRetryMs = 10, maxRetryMs = 40)
    private val sockets: Flow<SocketFactory?> = flowOf(SocketFactory.getDefault())

    private fun FakeGateway.link(from: Flow<SocketFactory?> = sockets, timings: LinkTimings = fast) =
        NmeaLink(from, host, port, timings)

    /** Junta los eventos mientras el test maneja el gateway. */
    private fun probing(link: NmeaLink, test: suspend CoroutineScope.(Channel<LinkEvent>) -> Unit) = runBlocking {
        withTimeout(10_000) {
            val events = Channel<LinkEvent>(Channel.UNLIMITED)
            // En otro hilo: el test bloquea el suyo esperando al gateway.
            val job = launch(Dispatchers.IO) { link.events().collect(events::send) }
            test(events)
            job.cancel()
        }
    }

    private suspend fun Channel<LinkEvent>.expect(vararg expected: LinkEvent) =
        expected.forEach { assertEquals(it, receive()) }

    @Test
    fun `entrega cada linea y se reconecta cuando el gateway corta`() = FakeGateway().use { gateway ->
        probing(gateway.link()) { events ->
            gateway.awaitClient().run {
                sendLines(WIND, FIX)
                close()
            }
            events.expect(
                LinkEvent.Connecting,
                LinkEvent.Connected,
                LinkEvent.Line(WIND),
                LinkEvent.Line(FIX),
                LinkEvent.Closed(CloseCause.CLOSED_BY_GATEWAY, 10),
                LinkEvent.Connecting,
                LinkEvent.Connected,
            )
        }
    }

    @Test
    fun `un socket mudo se da por muerto, y la espera crece hasta el tope`() = FakeGateway().use { gateway ->
        probing(gateway.link(timings = fast.copy(silenceTimeoutMs = 50))) { events ->
            listOf(10L, 20L, 40L, 40L).forEach { wait ->
                events.expect(LinkEvent.Connecting, LinkEvent.Connected, LinkEvent.Closed(CloseCause.SILENT, wait))
            }
        }
    }

    @Test
    fun `los datos devuelven la espera al minimo`() = FakeGateway().use { gateway ->
        probing(gateway.link(timings = fast.copy(silenceTimeoutMs = 100))) { events ->
            events.expect(LinkEvent.Connecting, LinkEvent.Connected, LinkEvent.Closed(CloseCause.SILENT, 10))
            gateway.awaitClient()
            gateway.awaitClient().sendLines(WIND)
            events.expect(
                LinkEvent.Connecting,
                LinkEvent.Connected,
                LinkEvent.Line(WIND),
                LinkEvent.Closed(CloseCause.SILENT, 10),
            )
        }
    }

    @Test
    fun `puerto cerrado es una conexion rechazada`() {
        // Sin FakeGateway: con un hilo en accept(), el puerto sigue abierto un instante tras el close().
        val port = ServerSocket(0).use { it.localPort }
        probing(NmeaLink(sockets, "127.0.0.1", port, fast)) { events ->
            events.expect(LinkEvent.Connecting, LinkEvent.Closed(CloseCause.REFUSED, 10))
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
            probing(NmeaLink(flowOf(FailingSockets(failure)), "127.0.0.1", 1, fast)) { events ->
                events.expect(LinkEvent.Connecting, LinkEvent.Closed(cause, 10))
            }
        }
    }

    @Test
    fun `un corte brusco no es un cierre ordenado`() = FakeGateway().use { gateway ->
        probing(gateway.link()) { events ->
            gateway.awaitClient().run {
                setSoLinger(true, 0) // RST en vez de FIN
                close()
            }
            events.expect(LinkEvent.Connecting, LinkEvent.Connected, LinkEvent.Closed(CloseCause.BROKEN, 10))
        }
    }

    @Test
    fun `sin wifi espera, y al perderla suelta la conexion`() = FakeGateway().use { gateway ->
        val wifi = MutableStateFlow<SocketFactory?>(null)
        probing(gateway.link(from = wifi, timings = fast.copy(silenceTimeoutMs = 5_000))) { events ->
            events.expect(LinkEvent.WaitingForWifi)
            wifi.value = SocketFactory.getDefault()
            val client = gateway.awaitClient()
            events.expect(LinkEvent.Connecting, LinkEvent.Connected)
            wifi.value = null
            events.expect(LinkEvent.WaitingForWifi)
            assertEquals("el gateway tiene que ver el cierre", -1, client.getInputStream().read())
        }
    }

    @Test
    fun `cancelar cierra el socket aunque la lectura este bloqueada, y nunca se escribio nada`() =
        FakeGateway().use { gateway ->
            lateinit var client: Socket
            probing(gateway.link(timings = fast.copy(silenceTimeoutMs = 60_000))) { events ->
                client = gateway.awaitClient()
                events.expect(LinkEvent.Connecting, LinkEvent.Connected)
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
