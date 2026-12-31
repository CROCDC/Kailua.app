package app.kailua.feature.logs

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.LinkStatus
import app.kailua.core.domain.logs.LogFile
import app.kailua.core.domain.logs.ReplayLog
import app.kailua.core.domain.logs.recordings
import app.kailua.core.testing.FakeBoatRepository
import app.kailua.core.testing.FakeConnection
import app.kailua.core.testing.FakeLogRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w800dp-h1280dp")
class LogsRouteTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val log = LogFile("a.txt", 100, 1)
    private val nmea = LogFile("nmea-2026-12-26_14-32-10.txt", 100, 5)
    private val track = LogFile("datos-2026-12-26_14-32-10.csv", 50, 5)
    private val boat = FakeBoatRepository()
    private val connection = FakeConnection()
    private val logs = FakeLogRepository(log)
    private val viewModel = LogsViewModel(boat, logs, ReplayLog(boat, connection))

    @Before
    fun setUp() {
        compose.setContent { InstrumentLogsRoute(viewModel) }
        waitForText("a.txt")
    }

    private fun waitForText(text: String) = compose.waitUntil(text, 10_000) {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitForGone(text: String) = compose.waitUntil("sin $text", 10_000) {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty()
    }

    private fun tap(text: String) = compose.onNodeWithText(text).performClick()

    /** La grabación de una conexión, además del registro suelto. */
    private fun recorded() {
        logs.put(nmea)
        logs.put(track)
        waitForText("Sábado 26 de diciembre, 14:32")
    }

    private fun sent(): Intent {
        @Suppress("DEPRECATION")
        return shadowOf(compose.activity).nextStartedActivity.getParcelableExtra(Intent.EXTRA_INTENT)!!
    }

    @Test
    fun `descarga, y si no puede lo dice`() {
        tap("Descargar")
        waitForText("Guardado en Descargas: a.txt")
        assertEquals(listOf(log), logs.downloaded)
        logs.fails = true
        tap("Descargar")
        waitForText("No se pudo guardar a.txt")
    }

    @Test
    fun `de una grabacion se descargan los dos archivos`() {
        recorded()
        compose.onAllNodesWithText("Descargar")[0].performClick()
        waitForText("Guardado en Descargas: ${nmea.name} y ${track.name}")
        assertEquals(listOf(nmea, track), logs.downloaded)
    }

    @Test
    fun `comparte dando permiso de lectura`() {
        tap("Compartir")
        val send = sent()
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("text/plain", send.type)
        @Suppress("DEPRECATION")
        assertEquals(Uri.parse("content://registros/a.txt"), send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }

    @Test
    fun `una grabacion se comparte entera`() {
        recorded()
        compose.onAllNodesWithText("Compartir")[0].performClick()
        val send = sent()
        assertEquals(Intent.ACTION_SEND_MULTIPLE, send.action)
        assertEquals("*/*", send.type)
        @Suppress("DEPRECATION")
        assertEquals(
            listOf(nmea, track).map { Uri.parse("content://registros/${it.name}") },
            send.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM),
        )
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }

    @Test
    fun `reproduce y corta`() {
        tap("Reproducir")
        assertEquals(listOf("encender"), connection.calls)
        boat.session.value = BoatSession(DataSource.REPLAY, LinkStatus.CONNECTED)
        tap("Cortar la reproducción")
        assertEquals(listOf("reproducir a.txt", "cortar"), boat.calls)
    }

    @Test
    fun `de una grabacion se reproduce el NMEA, y de una planilla sola nada`() {
        recorded()
        compose.onAllNodesWithText("Reproducir")[0].performClick()
        assertEquals(listOf("reproducir ${nmea.name}"), boat.calls)
        viewModel.replay(listOf(track).recordings().single())
        assertEquals(1, boat.calls.size)
    }

    @Test
    fun `borra solo despues de confirmar`() {
        tap("Borrar")
        assertEquals(1, logs.list().size)
        tap("Borrarlo")
        waitForText("Borrado: a.txt")
        assertTrue(logs.list().isEmpty())
    }

    @Test
    fun `una grabacion se borra entera`() {
        recorded()
        compose.onAllNodesWithText("Borrar")[0].performClick()
        tap("Borrarlo")
        waitForText("Borrado: ${nmea.name} y ${track.name}")
        assertEquals(listOf(log), logs.list())
        waitForGone("Sábado 26 de diciembre")
    }

    @Test
    fun `si no se pudo borrar no dice que se borro`() {
        logs.locked = true
        tap("Borrar")
        tap("Borrarlo")
        waitForText("No se pudo borrar a.txt.")
        compose.onNodeWithText("a.txt").assertExists()

        // La que se está grabando no ofrece borrar; si igual llega el pedido, explica qué falta.
        recorded()
        boat.session.value = BoatSession(recording = setOf(nmea.name, track.name))
        viewModel.delete(listOf(nmea, track).recordings().single())
        waitForText("Se está grabando: para borrarla, primero hay que terminarla.")
        assertEquals(3, logs.list().size)
    }

    @Test
    fun `lo que se graba o se comprime aparece solo, sin salir de la pantalla`() {
        recorded()
        logs.delete(nmea)
        logs.put(nmea.copy(name = "${nmea.name}.gz", bytes = 20))
        waitForText("70 B")
        compose.onAllNodesWithText("Sábado 26 de diciembre, 14:32").fetchSemanticsNodes().let { assertEquals(1, it.size) }
    }

    @Test
    fun `lo que se esta grabando crece a la vista`() {
        recorded()
        boat.session.value = BoatSession(link = LinkStatus.CONNECTED, nowMs = 1_000, recording = setOf(nmea.name, track.name))
        waitForText("Grabando desde las 14:32")
        logs.put(nmea.copy(bytes = 5_000), tell = false)
        boat.session.value = boat.session.value.tick(12_000, 0.0)
        waitForText(" kB") // antes eran 150 B
    }

    @Test
    fun `termina la grabacion y empieza otra`() {
        recorded()
        boat.session.value = BoatSession(link = LinkStatus.CONNECTED, recording = setOf(nmea.name, track.name))
        tap("Terminar la grabación")
        compose.waitUntil("terminar", 10_000) { boat.calls.toList() == listOf("terminar la grabación") }

        boat.session.value = BoatSession(link = LinkStatus.CONNECTED, recordingEnded = true)
        waitForText("Grabación terminada: ya se puede borrar.")
        tap("Grabar")
        compose.waitUntil("grabar", 10_000) { boat.calls.last() == "grabar" }
    }

    @Test
    fun `importa el archivo elegido, y si no se lee lo dice`() {
        pick(Uri.parse("content://otra/1"))
        waitForText("Importado: importado")
        logs.fails = true
        pick(Uri.parse("content://otra/2"))
        waitForText("No se pudo leer ese archivo.")
        pick(null) // canceló: no pasa nada
        assertEquals(2, logs.list().size)
    }

    private fun pick(uri: Uri?) {
        tap("Importar un registro")
        val request = shadowOf(compose.activity).nextStartedActivityForResult
        compose.runOnUiThread {
            val result = if (uri == null) Activity.RESULT_CANCELED else Activity.RESULT_OK
            shadowOf(compose.activity).receiveResult(request.intent, result, uri?.let { Intent().setData(it) })
        }
    }
}
