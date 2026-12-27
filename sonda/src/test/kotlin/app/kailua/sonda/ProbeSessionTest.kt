package app.kailua.sonda

import app.kailua.sonda.link.LinkEvent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ProbeSessionTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun TestScope.session() = ProbeSession(backgroundScope) { testScheduler.currentTime }

    private val wind = flow {
        emit(LinkEvent.Connected)
        emit(LinkEvent.Line(WIND))
        awaitCancellation()
    }

    @Test
    fun `guarda el crudo y deja correr el reloj aunque no llegue nada`() = runTest {
        val session = session()
        val raw = folder.newFile()
        session.start(wind, raw)
        advanceTimeBy(7_001)
        assertEquals("0 $WIND\n", raw.readText())
        assertEquals(raw, session.rawFile)
        assertEquals(null, session.state.value.wind.current(session.state.value.nowMs))
    }

    @Test
    fun `empezar dos veces no abre dos conexiones`() = runTest {
        val session = session()
        var opened = 0
        val counting = flow<LinkEvent> {
            opened++
            awaitCancellation()
        }
        session.start(counting, folder.newFile())
        session.start(counting, folder.newFile())
        runCurrent()
        assertEquals(1, opened)
    }

    @Test
    fun `parar y volver a empezar enseguida deja la prueba nueva corriendo`() = runTest {
        val session = session()
        session.start(wind, folder.newFile())
        runCurrent()
        session.stop()
        session.start(wind, folder.newFile())
        runCurrent()
        assertEquals(LinkStatus.CONNECTED, session.state.value.status)
        assertEquals(1, session.state.value.phases.single().lines)

        session.stop()
        runCurrent()
        assertFalse(session.state.value.running)
    }

    @Test
    fun `solo se marcan fases con la prueba en marcha`() = runTest {
        val session = session()
        session.mark()
        assertEquals(0, session.state.value.phases.size)
        session.start(wind, folder.newFile())
        runCurrent()
        session.mark()
        assertEquals(2, session.state.value.phases.size)
    }
}
