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
    private val boat = FakeBoatRepository()
    private val connection = FakeConnection()
    private val logs = FakeLogRepository(log)

    @Before
    fun setUp() {
        val viewModel = LogsViewModel(boat, logs, ReplayLog(boat, connection))
        compose.setContent { InstrumentLogsRoute(viewModel) }
        waitForText("a.txt")
    }

    private fun waitForText(text: String) = compose.waitUntil(text, 10_000) {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun tap(text: String) = compose.onNodeWithText(text).performClick()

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
    fun `comparte dando permiso de lectura`() {
        tap("Compartir")
        @Suppress("DEPRECATION")
        val send = shadowOf(compose.activity).nextStartedActivity.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        @Suppress("DEPRECATION")
        assertEquals(Uri.parse("content://registros/a.txt"), send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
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
    fun `borra solo despues de confirmar`() {
        tap("Borrar")
        assertEquals(1, logs.list().size)
        tap("Borrarlo")
        waitForText("Borrado: a.txt")
        assertTrue(logs.list().isEmpty())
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
