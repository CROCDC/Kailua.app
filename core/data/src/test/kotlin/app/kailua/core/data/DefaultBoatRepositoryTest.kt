package app.kailua.core.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.kailua.core.data.logs.LogStore
import app.kailua.core.data.settings.DataStoreSettingsRepository
import app.kailua.core.domain.CloseCause
import app.kailua.core.data.source.SourceFactory
import app.kailua.core.domain.AnemometerStatus
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.BoatState
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.LinkStatus
import app.kailua.core.domain.logs.LogFile
import app.kailua.core.testing.FIX
import app.kailua.core.testing.FakeGateway
import app.kailua.core.testing.WIND
import app.kailua.core.testing.sendLines
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.GZIPInputStream
import javax.net.SocketFactory

/** El repositorio entero contra un gateway falso, con sockets de verdad. */
class DefaultBoatRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val gateway = FakeGateway()
    private val wifi = MutableStateFlow<SocketFactory?>(SocketFactory.getDefault())

    /** Adelantarlo hace envejecer los datos sin esperar. */
    private val skippedMs = AtomicLong()
    private val monotonic = MonotonicClock { System.nanoTime() / 1_000_000 + skippedMs.get() }
    private val wall = WallClock { Instant.parse("2026-12-26T15:00:00Z") }
    private val settings by lazy {
        DataStoreSettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "a.preferences_pb") })
    }
    private val logs by lazy { LogStore(File(folder.root, "registros"), wall) }
    private val repository by lazy {
        DefaultBoatRepository(settings, SourceFactory({ wifi }, wall), logs, monotonic, wall, scope)
    }

    @Before
    fun setUp() = runBlocking { settings.setGateway(gateway.host, gateway.port) }

    @After
    fun tearDown() {
        scope.cancel()
        gateway.close()
    }

    private fun await(what: String, condition: (BoatSession) -> Boolean): BoatSession = runBlocking {
        try {
            withTimeout(10_000) { repository.session.first(condition) }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            throw AssertionError("No llegó: $what. Quedó en ${repository.session.value}", e)
        }
    }

    private fun textOf(recording: Set<String>, start: String = "nmea") =
        logs.file(LogFile(recording.single { it.startsWith(start) }, 0, 0)).readText()

    private fun connected() = repository.connect().let { gateway.awaitClient() }

    @Test
    fun `del socket al estado del barco y al registro`() {
        assertEquals(LinkStatus.DISCONNECTED, repository.session.value.link)
        connected().sendLines(WIND, FIX)
        val session = await("viento real") { it.boat.twd != null }
        assertEquals(157.5, session.boat.twd!!.value, 0.1)
        assertEquals(DataSource.LIVE, session.boat.sog!!.source)
        assertEquals(LinkStatus.CONNECTED, session.link)
        assertEquals(AnemometerStatus.STEADY, session.diagnostics.anemometer.status(session.connectedMs, session.nowMs))
        assertEquals(listOf("# Conectando", "# Conectado", WIND, FIX), session.lines.map { it.text })
        assertEquals(4, textOf(session.recording).lines().dropLast(1).size)

        repository.disconnect()
        val after = await("desconectado") { it.link == LinkStatus.DISCONNECTED }
        assertEquals("cortado no quedan datos", BoatState(nowMs = after.nowMs), after.boat)
        assertTrue(after.recording.isEmpty())
        assertEquals("las líneas quedan para leerlas", 4, after.lines.size)
    }

    @Test
    fun `graba posicion, velocidad y viento segundo a segundo, sin que nadie lo pida`() {
        val client = connected()
        repeat(12) {
            client.sendLines(WIND, FIX)
            Thread.sleep(200)
        }
        val rows = textOf(repository.session.value.recording, "datos").trim().lines()
        assertTrue("$rows", rows.size in 3..4)
        assertTrue(rows[1], rows[1].contains(",-34.675000,-57.920833,5.0,90.0,12.1,45,9.2,68,158,1.9,"))
    }

    @Test
    fun `los datos vencen aunque no llegue nada mas`() {
        connected().sendLines(WIND)
        await("viento") { it.boat.aws != null }
        skippedMs.set(6_000)
        assertNull(await("vencido") { it.boat.aws == null }.boat.awa)
        assertEquals(LinkStatus.CONNECTED, repository.session.value.link)
    }

    @Test
    fun `un corte se cuenta, se anota y se reconecta`() {
        connected().close()
        val dropped = await("corte") { it.link == LinkStatus.RETRYING }
        assertEquals(CloseCause.CLOSED_BY_GATEWAY, dropped.lastDrop)
        gateway.awaitClient()
        val again = await("reconectado") { it.link == LinkStatus.CONNECTED && it.lastDrop != null }
        assertEquals(1, again.diagnostics.drops[CloseCause.CLOSED_BY_GATEWAY])
        assertTrue(textOf(again.recording).contains("# Corte: la cerró el gateway"))
    }

    @Test
    fun `sin wifi espera`() {
        wifi.value = null
        repository.connect()
        await("espera") { it.link == LinkStatus.WAITING_WIFI }
    }

    @Test
    fun `la alineacion se aplica sin reconectar`() {
        connected().sendLines(WIND)
        await("viento") { it.boat.awa?.value == 45.0 }
        runBlocking { settings.setAlignment(-5.0) }
        assertEquals(LinkStatus.CONNECTED, await("corregido") { it.boat.awa?.value == 40.0 }.link)
    }

    @Test
    fun `pasar al simulador suelta el gateway, y lo simulado no se graba`() {
        val client = connected()
        val recorded = await("conectado") { it.link == LinkStatus.CONNECTED }.recording
        runBlocking { settings.setSimulator(true) }
        val session = await("simulado") { it.boat.tws != null }
        assertEquals(DataSource.SIMULATOR, session.source)
        assertEquals(DataSource.SIMULATOR, session.boat.tws!!.source)
        assertTrue(session.recording.isEmpty())
        assertEquals("el gateway ve el cierre", -1, client.getInputStream().read())
        assertEquals(recorded, logs.list().map { it.name }.toSet())
    }

    @Test
    fun `reproduce un registro y al terminar vuelve al gateway`() {
        // La última línea da tiempo a ver el estado: al terminar el archivo se borra enseguida.
        val file = logs.import("viejo", "12:00:00 $WIND\n12:00:00 $FIX\n12:00:01 $WIND\n".byteInputStream())
        repository.replay(file)
        val replayed = await("reproducido") { it.source == DataSource.REPLAY && it.boat.tws != null }
        assertEquals(DataSource.REPLAY, replayed.boat.aws!!.source)
        assertTrue(replayed.recording.isEmpty())
        gateway.awaitClient()
        assertTrue(await("en vivo") { it.source == DataSource.LIVE && it.link == LinkStatus.CONNECTED }.isRecording)
    }

    @Test
    fun `cortar la reproduccion vuelve al gateway`() {
        val file = logs.import("largo", "12:00:00 $WIND\n12:00:10 $WIND\n".byteInputStream())
        repository.replay(file)
        await("reproduciendo") { it.source == DataSource.REPLAY && it.boat.aws != null }
        repository.stopReplay()
        assertNull(await("en vivo") { it.source == DataSource.LIVE && it.link == LinkStatus.CONNECTED }.boat.aws)
    }

    @Test
    fun `terminar la grabacion empieza otra en el acto, sin dejar de grabar ni soltar el gateway`() {
        val client = connected()
        client.sendLines(WIND)
        val first = await("grabando") { it.boat.aws != null && it.link == LinkStatus.CONNECTED }.recording
        assertEquals(2, first.size)
        repository.cutRecording()
        val second = repository.session.value
        assertTrue("sigue grabando", second.isRecording)
        assertEquals(LinkStatus.CONNECTED, second.link)
        assertEquals(2, second.recording.size)
        assertTrue("en otros archivos", second.recording.none { it in first })
        client.sendLines(FIX)
        waitFor("grabada en la nueva") { FIX in textOf(second.recording) }
        assertEquals("una sola a la vez", 4, logs.list().size)
        // Lo terminado queda comprimido, como el de cualquier conexión anterior, y se puede borrar.
        val compressed = first.single { it.startsWith("nmea") } + ".gz"
        waitFor("comprimido") { compressed in logs.list().map { it.name } }
        assertEquals(listOf("# Conectando", "# Conectado", WIND), recorded(compressed).map { it.substringAfter(".000 ") })
        logs.list().filterNot { it.name in second.recording }.forEach(logs::delete)
        assertEquals(second.recording, logs.list().map { it.name }.toSet())
        assertTrue(repository.session.value.isRecording)
    }

    @Test
    fun `por mas que se corte la grabacion, cada linea que llega queda guardada una vez`() {
        val client = connected()
        await("conectado") { it.link == LinkStatus.CONNECTED }
        val sent = (1..300).map { "\$KAI,$it" }
        val cutter = Thread { repeat(10) { repository.cutRecording().also { Thread.sleep(15) } } }.apply { start() }
        sent.chunked(10).forEach {
            client.sendLines(*it.toTypedArray())
            Thread.sleep(5)
        }
        cutter.join()
        await("llegó todo") { session -> session.lines.any { it.text == sent.last() } }
        repository.disconnect()
        await("desconectado") { it.link == LinkStatus.DISCONNECTED }
        val saved = logs.list().filterNot { it.isTrack }.sortedBy { it.modifiedMs }
            .flatMap { recorded(it.name) }.map { it.substringAfter(".000 ") }.filter { it.startsWith("\$KAI") }
        assertEquals("ni una perdida ni una repetida", sent.toSet(), saved.toSet())
        assertEquals(sent.size, saved.size)
        assertEquals("once grabaciones, de dos archivos", 22, logs.list().size)
    }

    @Test
    fun `sin datos del barco no hay grabacion que cortar`() {
        repository.cutRecording()
        assertEquals(BoatSession(), repository.session.value)
        runBlocking { settings.setSimulator(true) }
        repository.connect()
        await("simulado") { it.boat.tws != null }
        repository.cutRecording()
        assertFalse(repository.session.value.isRecording)
        assertTrue(logs.list().isEmpty())
    }

    /** Las líneas de un NMEA guardado, esté comprimido o no. */
    private fun recorded(name: String): List<String> {
        val file = logs.file(LogFile(name, 0, 0))
        val input = if (file.name.endsWith(".gz")) GZIPInputStream(file.inputStream()) else file.inputStream()
        return input.bufferedReader().use { it.readLines() }
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val limit = System.nanoTime() + 10_000_000_000
        while (!condition()) {
            if (System.nanoTime() > limit) throw AssertionError("No llegó: $what")
            Thread.sleep(20)
        }
    }

    @Test
    fun `conectar dos veces no abre dos conexiones, y se puede volver a conectar`() {
        val first = connected()
        repository.connect()
        await("conectado") { it.link == LinkStatus.CONNECTED }
        repository.disconnect()
        repository.connect()
        assertNotSame(first, gateway.awaitClient())
        assertEquals(-1, first.getInputStream().read())
        await("reconectado") { it.link == LinkStatus.CONNECTED }
    }
}
