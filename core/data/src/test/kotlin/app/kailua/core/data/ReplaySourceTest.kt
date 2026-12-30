package app.kailua.core.data

import app.kailua.core.domain.SourceEvent
import app.kailua.core.data.source.replaySource
import app.kailua.core.data.source.simulatorSource
import app.kailua.core.testing.FIX
import app.kailua.core.testing.WIND
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDateTime
import java.util.zip.GZIPOutputStream

@OptIn(ExperimentalCoroutinesApi::class)
class ReplaySourceTest {

    @get:Rule
    val folder = TemporaryFolder()

    /** Cada frase con el milisegundo en que salió. */
    private suspend fun TestScope.replay(vararg lines: String): List<Pair<Long, String>> {
        val file = folder.newFile().apply { writeText(lines.joinToString("\n")) }
        return replaySource(file, StandardTestDispatcher(testScheduler))
            .map { currentTime to it }.toList()
            .mapNotNull { (at, event) -> (event as? SourceEvent.Line)?.let { at to it.text } }
    }

    @Test
    fun `tambien lee los comprimidos, y uno vacio termina enseguida`() = runTest {
        val file = folder.newFile()
        GZIPOutputStream(file.outputStream()).use { it.write("12:00:00 $WIND\n".toByteArray()) }
        assertTrue(SourceEvent.Line(WIND) in replaySource(file, StandardTestDispatcher(testScheduler)).toList())
        assertEquals(emptyList<Any>(), replay())
    }

    @Test
    fun `respeta el ritmo original y saltea los eventos`() = runTest {
        assertEquals(
            listOf(0L to WIND, 250L to FIX, 1_250L to WIND),
            replay(
                "2026-12-26 15:00:00.000 # Conectado",
                "2026-12-26 15:00:00.000 $WIND",
                "2026-12-26 15:00:00.250 $FIX",
                "",
                "2026-12-26 15:00:01.250 $WIND",
            ),
        )
    }

    @Test
    fun `cruza la medianoche y acorta los huecos largos`() = runTest {
        assertEquals(
            listOf(0L, 1_000L, 11_000L),
            replay("[23:59:59] $WIND", "[00:00:00] $WIND", "[01:00:00] $WIND").map { it.first },
        )
    }

    @Test
    fun `sin hora va al ritmo del equipo`() = runTest {
        assertEquals(listOf(160L to WIND, 320L to FIX), replay(WIND, FIX))
    }

    @Test
    fun `el simulador manda viento y posicion cada segundo`() = runTest {
        val events = simulatorSource(LocalDateTime.of(2026, 12, 26, 15, 0)).take(10).toList()
        assertEquals(SourceEvent.Connected, events.first())
        val lines = events.drop(1).map { (it as SourceEvent.Line).text }
        assertEquals(3, lines.count { it.startsWith("\$WIMWV") })
        assertTrue(lines[0].startsWith("\$GNRMC,150000.00") && lines[3].startsWith("\$GNRMC,150001.00"))
        assertEquals(2_000, currentTime)
    }
}
