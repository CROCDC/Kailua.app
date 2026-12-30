package app.kailua.feature.logs

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.LinkStatus
import app.kailua.core.domain.RawLine
import app.kailua.core.domain.logs.LogFile
import app.kailua.core.domain.DataSource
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
    private val current = LogFile("actual.txt", 100, 2)
    private fun line(text: String) = RawLine(Instant.EPOCH, text)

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
            LogsState(listOf(old), message = "Listo"),
            LogsActions(
                download = { calls += "bajar ${it.name}" },
                share = { calls += "compartir ${it.name}" },
                delete = { calls += "borrar ${it.name}" },
                replay = { calls += "reproducir ${it.name}" },
                import = { calls += "importar" },
            ),
        )
        compose.onNodeWithText("Listo").assertIsDisplayed()
        listOf("Descargar", "Compartir", "Reproducir", "Importar un registro", "Borrar").forEach {
            compose.onNodeWithText(it).performClick()
        }
        compose.onNodeWithText("Cancelar").performClick()
        compose.onNodeWithText("Borrar").performClick()
        assertEquals(listOf("bajar viejo.txt", "compartir viejo.txt", "reproducir viejo.txt", "importar"), calls)
        compose.onNodeWithText("Borrarlo").performClick()
        assertEquals("borrar viejo.txt", calls.last())
    }

    @Test
    fun `el que se esta grabando no se borra ni se reproduce`() {
        show(BoatSession(recording = setOf(current.name)), LogsState(listOf(current, old)))
        compose.onNode(hasText("grabando", substring = true)).assertIsDisplayed()
        compose.onAllNodesWithText("Descargar").assertCountEquals(2)
        compose.onAllNodesWithText("Borrar").assertCountEquals(1)
        compose.onAllNodesWithText("Reproducir").assertCountEquals(1)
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
    fun `la planilla se descarga pero no se reproduce`() {
        show(BoatSession(), LogsState(listOf(LogFile("datos.csv", 1, 1))))
        compose.onNodeWithText("Descargar").assertIsDisplayed()
        compose.onAllNodesWithText("Reproducir").assertCountEquals(0)
    }
}
