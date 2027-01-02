package app.kailua.core.data

import app.kailua.core.data.update.ApkDownloader
import app.kailua.core.data.update.ApkInstaller
import app.kailua.core.data.update.BackgroundUpdater
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.LinkStatus
import app.kailua.core.domain.RawLine
import app.kailua.core.domain.SourceEvent
import app.kailua.core.domain.update.Interrupted
import app.kailua.core.domain.update.Release
import app.kailua.core.domain.update.UpdateProgress
import app.kailua.core.nmea.NmeaWriter
import app.kailua.core.testing.FakeAppLog
import app.kailua.core.testing.FakeBoatRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.time.Instant

/** Cuándo instala: nunca sin que se lo digan, ni con el barco conectado, ni en un corte en plena navegación. */
@OptIn(ExperimentalCoroutinesApi::class)
class BackgroundUpdaterTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val boat = FakeBoatRepository()
    private val log = FakeAppLog()
    private val installed = mutableListOf<String>()
    private var visible = false
    private var newest: Release? = null
    private var installer = ApkInstaller { apk, _ -> installed += apk.readText() }
    private val release by lazy { Release(9, server.url("/a.apk").toString()) }

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.close()

    private fun updater(scope: CoroutineScope) = BackgroundUpdater(
        File(folder.root, "marca"), { newest }, ApkDownloader(File(folder.root, "apk")), { apk, onConfirm -> installer.install(apk, onConfirm) },
        boat, { visible }, scope, log,
    )

    private fun link(status: LinkStatus) {
        boat.session.value = BoatSession(link = status)
    }

    private fun receiveData() {
        boat.session.value = BoatSession().on(SourceEvent.Connected).on(SourceEvent.Line(NmeaWriter.mwv(45, 5.0)))
    }

    private fun BoatSession.on(event: SourceEvent) = on(event, nowMs = 0, RawLine(Instant.EPOCH, ""))

    /** La descarga va por la red de verdad: se espera en tiempo real; lo demás es virtual. */
    private fun TestScope.await(updater: BackgroundUpdater, what: (UpdateProgress) -> Boolean) {
        val limit = System.nanoTime() + 10_000_000_000
        while (!what(updater.progress.value)) {
            check(System.nanoTime() < limit) { "Quedó en ${updater.progress.value}" }
            Thread.sleep(5)
            runCurrent()
        }
        runCurrent()
    }

    private fun TestScope.start(updater: BackgroundUpdater) {
        server.enqueue(MockResponse(body = "apk"))
        updater.install(release)
        updater.install(release) // el segundo toque no arranca otra
        // Antes de largarla: va en otro hilo, y puede terminar enseguida.
        assertTrue(updater.progress.value is UpdateProgress.Downloading)
        runCurrent()
    }

    private fun TestScope.download(updater: BackgroundUpdater) {
        server.enqueue(MockResponse(body = "apk"))
        updater.download(release)
        updater.download(release)
        assertEquals(UpdateProgress.Downloading(release, 0), updater.progress.value)
        runCurrent()
    }

    @Test
    fun `baja sola, pero no instala hasta que se lo digan`() = runTest {
        link(LinkStatus.WAITING_WIFI)
        val updater = updater(backgroundScope)
        download(updater)
        await(updater) { it == UpdateProgress.Ready(release) }
        testScheduler.advanceTimeBy(8 * 3_600_000L)
        updater.download(release)
        assertEquals("ya la tiene", UpdateProgress.Ready(release), updater.progress.value)
        assertEquals(emptyList<String>(), installed)
        updater.install(release)
        await(updater) { it == UpdateProgress.Idle }
        assertEquals(listOf("apk"), installed)
        assertEquals("se baja una sola vez", 1, server.requestCount)
    }

    @Test
    fun `a bordo baja igual, y queda lista al desconectarse`() = runTest {
        receiveData()
        val updater = updater(backgroundScope)
        download(updater)
        await(updater) { it == UpdateProgress.WaitingToLeaveBoat(release) }
        link(LinkStatus.DISCONNECTED)
        await(updater) { it == UpdateProgress.Ready(release) }
        receiveData()
        await(updater) { it == UpdateProgress.WaitingToLeaveBoat(release) }
        updater.install(release)
        await(updater) { it == UpdateProgress.WaitingToLeaveBoat(release, accepted = true) }
        assertEquals("se volvió a conectar: espera", emptyList<String>(), installed)
        link(LinkStatus.DISCONNECTED)
        await(updater) { it == UpdateProgress.Idle }
        assertEquals(listOf("apk"), installed)
    }

    @Test
    fun `se puede decir que si mientras baja`() = runTest {
        link(LinkStatus.WAITING_WIFI)
        val updater = updater(backgroundScope)
        download(updater)
        updater.install(release)
        assertTrue("${updater.progress.value}", updater.progress.value.accepted || updater.progress.value is UpdateProgress.Ready)
        await(updater) { it == UpdateProgress.Idle }
        assertEquals(listOf("apk"), installed)
    }

    @Test
    fun `si baja sola y falla, no cuenta como pedida`() = runTest {
        link(LinkStatus.WAITING_WIFI)
        val updater = updater(backgroundScope)
        server.enqueue(MockResponse(code = 404))
        updater.download(release)
        await(updater) { it == UpdateProgress.Failed(release, "HTTP 404") }
        download(updater)
        await(updater) { it == UpdateProgress.Ready(release) }
    }

    @Test
    fun `una mas nueva reemplaza a la que quedo sin instalar, una mas vieja no`() = runTest {
        link(LinkStatus.WAITING_WIFI)
        val updater = updater(backgroundScope)
        download(updater)
        await(updater) { it == UpdateProgress.Ready(release) }
        val newer = Release(11, server.url("/b.apk").toString())
        server.enqueue(MockResponse(body = "la nueva"))
        updater.download(newer)
        await(updater) { it == UpdateProgress.Ready(newer) }
        updater.download(release)
        assertEquals(UpdateProgress.Ready(newer), updater.progress.value)
        updater.install(newer)
        await(updater) { it == UpdateProgress.Idle }
        assertEquals(listOf("la nueva"), installed)
    }

    @Test
    fun `mientras se instala no se baja otra`() = runTest {
        link(LinkStatus.WAITING_WIFI)
        val updater = updater(backgroundScope)
        installer = ApkInstaller { _, _ -> CompletableDeferred<Unit>().await() }
        start(updater)
        await(updater) { it == UpdateProgress.Installing(release) }
        updater.download(Release(11, server.url("/b.apk").toString()))
        assertEquals(UpdateProgress.Installing(release), updater.progress.value)
    }

    @Test
    fun `sin haber estado conectado, baja e instala enseguida, y despues retoma`() = runTest {
        link(LinkStatus.WAITING_WIFI)
        val updater = updater(backgroundScope)
        start(updater)
        await(updater) { it == UpdateProgress.Idle }
        assertEquals(listOf("apk"), installed)
        assertEquals(1, server.requestCount)
        assertEquals("la conexión se retoma", Interrupted(connected = true, visible = false), updater.interrupted())
        assertNull("una sola vez", updater.interrupted())
    }

    @Test
    fun `conectado al barco espera a que se toque Desconectar`() = runTest {
        receiveData()
        val updater = updater(backgroundScope)
        start(updater)
        await(updater) { it == UpdateProgress.WaitingToLeaveBoat(release, accepted = true) }
        testScheduler.advanceTimeBy(8 * 3_600_000L)
        assertEquals(emptyList<String>(), installed)
        link(LinkStatus.DISCONNECTED)
        await(updater) { it == UpdateProgress.Idle }
        assertEquals(listOf("apk"), installed)
        assertNull("desconectado queda desconectado", updater.interrupted())
    }

    @Test
    fun `un corte en plena navegacion no es haberse ido`() = runTest {
        receiveData()
        val updater = updater(backgroundScope)
        start(updater)
        await(updater) { it == UpdateProgress.WaitingToLeaveBoat(release, accepted = true) }
        repeat(5) {
            link(LinkStatus.RETRYING)
            testScheduler.advanceTimeBy(BackgroundUpdater.AWAY_MS - 1)
            receiveData()
            runCurrent()
        }
        assertEquals(emptyList<String>(), installed)
        // Lejos del barco no para de reintentar, y eso no alarga la espera.
        repeat((BackgroundUpdater.AWAY_MS / 20_000).toInt() + 1) {
            link(LinkStatus.CONNECTING)
            testScheduler.advanceTimeBy(5_000)
            link(LinkStatus.RETRYING)
            testScheduler.advanceTimeBy(15_000)
        }
        await(updater) { it == UpdateProgress.Idle }
        assertEquals(listOf("apk"), installed)
    }

    @Test
    fun `un gateway que acepta y no manda nada no es estar a bordo`() = runTest {
        link(LinkStatus.CONNECTED)
        val updater = updater(backgroundScope)
        start(updater)
        await(updater) { it == UpdateProgress.Idle }
        assertEquals(listOf("apk"), installed)
    }

    @Test
    fun `si falla lo dice, no deja marca y se puede reintentar`() = runTest {
        link(LinkStatus.WAITING_WIFI)
        val updater = updater(backgroundScope)
        installer = ApkInstaller { _, _ -> throw IOException("no hay lugar en el equipo") }
        start(updater)
        await(updater) { it == UpdateProgress.Failed(release, "no hay lugar en el equipo", accepted = true) }
        assertTrue(log.entries.last(), "no hay lugar en el equipo" in log.entries.last())
        assertNull(updater.interrupted())
        installer = ApkInstaller { _, _ -> throw IOException() }
        start(updater)
        await(updater) { it == UpdateProgress.Failed(release, "falló la conexión", accepted = true) }
        installer = ApkInstaller { apk, _ -> installed += apk.readText() }
        start(updater)
        await(updater) { it == UpdateProgress.Idle }
        assertEquals(listOf("apk"), installed)
    }

    @Test
    fun `si mientras tanto salio otra, baja esa, tambien al reintentar`() = runTest {
        link(LinkStatus.WAITING_WIFI)
        val updater = updater(backgroundScope)
        // Sin respuesta de GitHub prueba con la ofrecida, que ya no está.
        server.enqueue(MockResponse(code = 404))
        updater.install(release)
        await(updater) { it == UpdateProgress.Failed(release, "HTTP 404", accepted = true) }

        newest = Release(11, server.url("/b.apk").toString())
        server.enqueue(MockResponse(body = "la nueva"))
        updater.install(release)
        await(updater) { it == UpdateProgress.Idle }
        assertEquals(listOf("la nueva"), installed)
        assertEquals(listOf("/a.apk", "/b.apk"), List(2) { server.takeRequest().url.encodedPath })
        assertTrue("Se instala el build 11" in log.entries)
    }

    @Test
    fun `una mas vieja que la ofrecida no la reemplaza`() = runTest {
        link(LinkStatus.WAITING_WIFI)
        newest = Release(8, server.url("/vieja.apk").toString())
        val updater = updater(backgroundScope)
        start(updater)
        await(updater) { it == UpdateProgress.Idle }
        assertEquals("/a.apk", server.takeRequest().url.encodedPath)
    }

    @Test
    fun `un rechazo de Android se avisa, no cierra la app`() = runTest {
        link(LinkStatus.WAITING_WIFI)
        val updater = updater(backgroundScope)
        installer = ApkInstaller { _, _ -> throw SecurityException("no tenés permiso") }
        start(updater)
        await(updater) { it == UpdateProgress.Failed(release, "no tenés permiso", accepted = true) }
    }

    @Test
    fun `si Android pide confirmar, se puede volver a mostrar`() = runTest {
        link(LinkStatus.WAITING_WIFI)
        val updater = updater(backgroundScope)
        val answer = CompletableDeferred<Unit>()
        var shown = 0
        installer = ApkInstaller { _, onConfirm ->
            onConfirm { shown++ }
            answer.await()
        }
        updater.confirm()
        start(updater)
        await(updater) { it == UpdateProgress.WaitingForConfirmation(release) }
        updater.confirm()
        assertEquals(1, shown)
        answer.complete(Unit)
        await(updater) { it == UpdateProgress.Idle }
        updater.confirm()
        assertEquals("ya no hay nada que confirmar", 1, shown)
    }

    @Test
    fun `se acuerda de si estaba a la vista`() = runTest {
        link(LinkStatus.DISCONNECTED)
        visible = true
        val updater = updater(backgroundScope)
        start(updater)
        await(updater) { it == UpdateProgress.Idle }
        assertEquals(Interrupted(connected = false, visible = true), updater.interrupted())
    }

    @Test
    fun `entiende la marca de las versiones anteriores`() = runTest {
        File(folder.root, "marca").createNewFile()
        assertEquals(Interrupted(connected = true, visible = false), updater(backgroundScope).interrupted())
    }
}
