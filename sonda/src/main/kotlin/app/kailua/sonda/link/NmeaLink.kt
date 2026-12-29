package app.kailua.sonda.link

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import java.io.IOException
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import javax.net.SocketFactory

sealed interface LinkEvent {
    data object WaitingForWifi : LinkEvent
    data object Connecting : LinkEvent
    data object Connected : LinkEvent
    data class Line(val text: String) : LinkEvent
    data class Closed(val cause: CloseCause, val retryInMs: Long) : LinkEvent
}

/** Por qué se cayó: es lo que distingue las formas en que el gateway puede no aceptar dos clientes. */
enum class CloseCause(val label: String) {
    REFUSED("conexión rechazada"),
    UNREACHABLE("sin ruta al gateway"),
    CONNECT_TIMEOUT("el gateway no contesta"),
    SILENT("conectado pero sin datos"),
    CLOSED_BY_GATEWAY("la cerró el gateway"),
    BROKEN("conexión cortada"),
}

data class LinkTimings(
    val connectTimeoutMs: Int = 5_000,
    val silenceTimeoutMs: Int = 10_000,
    val firstRetryMs: Long = 1_000,
    val maxRetryMs: Long = 15_000,
)

/**
 * Cliente TCP del gateway. Una sola conexión a la vez, y solo lectura: nunca abre el
 * flujo de salida del socket.
 *
 * @param sockets fábrica de sockets de la red WiFi, o null mientras no haya WiFi. Al cambiar
 *   de red, la conexión anterior se cierra antes de abrir la siguiente.
 */
class NmeaLink(
    private val sockets: Flow<SocketFactory?>,
    private val host: String,
    private val port: Int,
    private val timings: LinkTimings = LinkTimings(),
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    fun events(): Flow<LinkEvent> = sockets.flatMapLatest { factory ->
        if (factory == null) flowOf(LinkEvent.WaitingForWifi) else keepConnected(factory)
    }

    private fun keepConnected(factory: SocketFactory): Flow<LinkEvent> = flow {
        // Suelta el hilo de quien vigila la WiFi: si comparte dispatcher con este flujo, la
        // lectura bloqueante de abajo no lo dejaría enterarse de que la red se fue.
        yield()
        var retryMs = timings.firstRetryMs
        while (true) {
            emit(LinkEvent.Connecting)
            var gotData = false
            val cause = readUntilClosed(factory) { gotData = true }
            if (gotData) retryMs = timings.firstRetryMs
            emit(LinkEvent.Closed(cause, retryMs))
            delay(retryMs)
            retryMs = (retryMs * 2).coerceAtMost(timings.maxRetryMs)
        }
    }.flowOn(io)

    private suspend fun FlowCollector<LinkEvent>.readUntilClosed(
        factory: SocketFactory,
        onData: () -> Unit,
    ): CloseCause = coroutineScope {
        var socket: Socket? = null
        // Una lectura bloqueada no se entera de la cancelación: hay que cerrarle el socket.
        val closer = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                socket?.closeQuietly()
            }
        }
        var connected = false
        try {
            val open = factory.createSocket().also { socket = it }
            open.connect(InetSocketAddress(host, port), timings.connectTimeoutMs)
            open.soTimeout = timings.silenceTimeoutMs
            connected = true
            emit(LinkEvent.Connected)
            open.getInputStream().bufferedReader(Charsets.US_ASCII).forEachLineSuspending { line ->
                onData()
                emit(LinkEvent.Line(line))
            }
            CloseCause.CLOSED_BY_GATEWAY
        } catch (e: IOException) {
            ensureActive() // si el socket lo cerró la cancelación, no es una caída
            causeOf(e, connected)
        } finally {
            socket?.closeQuietly()
            closer.cancel()
        }
    }

    private suspend inline fun java.io.BufferedReader.forEachLineSuspending(block: (String) -> Unit) {
        while (true) block(readLine() ?: return)
    }

    private fun causeOf(e: IOException, connected: Boolean): CloseCause = when {
        e is SocketTimeoutException && connected -> CloseCause.SILENT
        e is SocketTimeoutException -> CloseCause.CONNECT_TIMEOUT
        connected -> CloseCause.BROKEN
        e is ConnectException && e.message.orEmpty().contains("refused", ignoreCase = true) -> CloseCause.REFUSED
        else -> CloseCause.UNREACHABLE
    }

    private fun Socket.closeQuietly() {
        try {
            close()
        } catch (_: IOException) {
            // Ya estaba roto; no queda nada por hacer.
        }
    }
}
