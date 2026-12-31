package app.kailua.feature.logs

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.LinkStatus
import app.kailua.core.domain.RawLine
import app.kailua.core.domain.logs.LogFile
import app.kailua.core.domain.logs.recordings
import app.kailua.core.ui.KailuaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w800dp-h1280dp")
class LogsScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val old = LogFile("viejo.txt", 2_000, 1)
    private val nmea = LogFile("nmea-2026-12-26_14-32-10.txt", 100, 5)
    private val track = LogFile("datos-2026-12-26_14-32-10.csv", 50, 5)
    private fun line(text: String) = RawLine(Instant.EPOCH, text)
    private fun logs(vararg files: LogFile, message: String? = null) = LogsState(files.toList().recordings(), message)

    private fun show(session: BoatSession, logs: LogsState = LogsState(), actions: LogsActions = LogsActions()) =
        compose.setContent { KailuaTheme(night = false) { LogsScreen(session, logs, actions) } }

    @Test
    fun `pausar congela las lineas y seguir vuelve a lo ultimo`() {
        var session by mutableStateOf(BoatSession(lines = listOf(line("PRIMERA"))))
        compose.setContent { KailuaTheme(night = false) { LogsScreen(session, LogsState(), LogsActions()) } }
        compose.onNodeWithText("Pausar").performClick()
        session = session.copy(lines = listOf(line("PRIMERA"), line("SEGUNDA")))
        compose.onAllNodesWithText("SEGUNDA", substring = true).assertCountEquals(0)
        compose.onNodeWithText("Seguir en vivo").performClick()
        compose.onNodeWithText("SEGUNDA", substring = true).assertIsDisplayed()
    }

    @Test
    fun `vacio lo explica`() {
        show(BoatSession())
        compose.onNodeWithText("Pausar").assertIsNotEnabled()
        compose.onNodeWithText("Todavía no hay registros", substring = true).assertIsDisplayed()
    }

    @Test
    fun `cada boton hace lo suyo, y borrar pregunta antes`() {
        val calls = mutableListOf<String>()
        show(
            BoatSession(),
            logs(old, message = "Listo"),
            LogsActions(
                download = { calls += "bajar ${it.id}" },
                share = { calls += "compartir ${it.id}" },
                delete = { calls += "borrar ${it.id}" },
                replay = { calls += "reproducir ${it.id}" },
                import = { calls += "importar" },
            ),
        )
        compose.onNodeWithText("Listo").assertIsDisplayed()
        listOf("Descargar", "Compartir", "Reproducir", "Importar un registro", "Borrar").forEach {
            compose.onNodeWithText(it).performClick()
        }
        compose.onNodeWithText("¿Borrar este registro?").assertIsDisplayed()
        compose.onNodeWithText("Cancelar").performClick()
        compose.onNodeWithText("Borrar").performClick()
        assertEquals(listOf("bajar viejo.txt", "compartir viejo.txt", "reproducir viejo.txt", "importar"), calls)
        compose.onNodeWithText("Borrarlo").performClick()
        assertEquals("borrar viejo.txt", calls.last())
    }

    @Test
    fun `los dos archivos de una conexion son una sola grabacion, con su hora de inicio`() {
        var deleted = ""
        show(BoatSession(), logs(nmea, track, old), LogsActions(delete = { deleted = it.files.names() }))
        compose.onNodeWithText("Sábado 26 de diciembre, 14:32").assertIsDisplayed()
        compose.onNode(hasText("Hasta las ", substring = true)).assertIsDisplayed()
        compose.onNode(hasText("NMEA y planilla", substring = true)).assertIsDisplayed()
        compose.onAllNodesWithText("Descargar").assertCountEquals(2) // la grabación y el viejo
        compose.onAllNodesWithText("Borrar")[0].performClick()
        compose.onNodeWithText("¿Borrar esta grabación?").assertIsDisplayed()
        compose.onNodeWithText("Borrarlo").performClick()
        assertEquals("se va entera", "${nmea.name} y ${track.name}", deleted)
    }

    @Test
    fun `la que se esta grabando dice desde cuando, y terminarla es empezar otra`() {
        var cut = 0
        show(
            BoatSession(link = LinkStatus.CONNECTED, recording = setOf(nmea.name, track.name)),
            logs(nmea, track, old),
            LogsActions(cutRecording = { cut++ }),
        )
        compose.onNodeWithText("Grabando desde las 14:32").assertIsDisplayed()
        compose.onAllNodesWithText("Grabando", substring = true).assertCountEquals(1) // una sola, no una por archivo
        compose.onAllNodesWithText("Descargar").assertCountEquals(2)
        compose.onAllNodesWithText("Borrar").assertCountEquals(1)
        compose.onAllNodesWithText("Reproducir").assertCountEquals(1)
        compose.onNodeWithText("Terminar y empezar otra").performClick()
        assertEquals(1, cut)
    }

    @Test
    fun `no hay forma de dejar de grabar, ni boton del que acordarse`() {
        var session by mutableStateOf(BoatSession(link = LinkStatus.CONNECTED, recording = setOf(nmea.name, track.name)))
        compose.setContent { KailuaTheme(night = false) { LogsScreen(session, logs(nmea, track), LogsActions()) } }
        // Grabando, desconectado, y conectado sin lugar en el equipo: en ninguno se ofrece.
        listOf(session, BoatSession(), BoatSession(link = LinkStatus.CONNECTED)).forEach { shown ->
            session = shown
            compose.waitForIdle()
            listOf("Grabar", "Parar", "Detener", "Terminar la grabación").forEach {
                compose.onAllNodesWithText(it).assertCountEquals(0)
            }
        }
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun `acostado entran las dos partes, y se corta la reproduccion`() {
        var stopped = 0
        show(
            BoatSession(DataSource.REPLAY, LinkStatus.CONNECTED, lines = listOf(line("PRIMERA"))),
            actions = LogsActions(stopReplay = { stopped++ }),
        )
        compose.onNodeWithText("PRIMERA", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Guardados").assertIsDisplayed()
        compose.onNodeWithText("En vivo").assertIsDisplayed()
        compose.onNodeWithText("Cortar la reproducción").performClick()
        assertEquals(1, stopped)
    }

    @Test
    fun `la planilla sola se descarga pero no se reproduce`() {
        show(BoatSession(), logs(LogFile("datos.csv", 1, 1)))
        compose.onNodeWithText("Descargar").assertIsDisplayed()
        compose.onAllNodesWithText("Reproducir").assertCountEquals(0)
    }
}
