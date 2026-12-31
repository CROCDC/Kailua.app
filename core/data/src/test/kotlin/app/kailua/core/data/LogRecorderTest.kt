package app.kailua.core.data

import app.kailua.core.data.logs.LogRecorder
import app.kailua.core.data.logs.LogStore
import app.kailua.core.domain.BoatState
import app.kailua.core.domain.RawLine
import app.kailua.core.testing.WIND
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class LogRecorderTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val now = AtomicReference(Instant.parse("2026-12-26T12:00:00Z"))
    private val dir by lazy { File(folder.root, "registros") }
    private val store by lazy { LogStore(dir, { now.get() }, ZoneOffset.UTC) }
    private val recorder by lazy { LogRecorder(store) }

    private fun names() = dir.list().orEmpty().toSet()
    private fun line(text: String) = RawLine(now.get(), text)

    @Test
    fun `sin conexion al barco no graba, aunque se lo pidan`() {
        recorder.start()
        recorder.append(line(WIND))
        recorder.append(now.get(), BoatState())
        recorder.stop()
        assertEquals(LogRecorder.Status(), recorder.status)
        assertTrue(names().isEmpty())
    }

    @Test
    fun `graba sola al conectar, y una sola por mas que se pida otra`() {
        recorder.connect()
        recorder.start()
        recorder.connect()
        assertEquals(setOf("nmea-2026-12-26_12-00-00.txt", "datos-2026-12-26_12-00-00.csv"), names())
        assertEquals(LogRecorder.Status(names(), ended = false), recorder.status)
    }

    @Test
    fun `terminada a mano no guarda mas, y la siguiente va a otro archivo`() {
        recorder.connect()
        recorder.append(line("PRIMERA"))
        recorder.stop()
        recorder.stop()
        assertEquals(LogRecorder.Status(ended = true), recorder.status)
        recorder.append(line("PERDIDA"))
        recorder.append(now.get(), BoatState())

        now.set(now.get().plusSeconds(60))
        recorder.start()
        recorder.append(line("SEGUNDA"))
        assertEquals(setOf("nmea-2026-12-26_12-01-00.txt", "datos-2026-12-26_12-01-00.csv"), recorder.status.files)
        assertFalse(recorder.status.ended)
        recorder.disconnect()
        assertEquals("desconectado no es terminada a mano", LogRecorder.Status(), recorder.status)

        assertEquals("2026-12-26 12:00:00.000 PRIMERA\n", File(dir, "nmea-2026-12-26_12-00-00.txt").readText())
        assertEquals("2026-12-26 12:01:00.000 SEGUNDA\n", File(dir, "nmea-2026-12-26_12-01-00.txt").readText())
        assertEquals(4, names().size)
    }

    @Test
    fun `con todos apurados a la vez, cada linea va entera a un solo archivo`() {
        recorder.connect()
        val writers = (1..4).map { writer ->
            thread { repeat(500) { recorder.append(line("linea $writer-$it")) } }
        }
        val switcher = thread {
            repeat(20) {
                recorder.stop()
                store.compressFinished()
                recorder.start()
                recorder.start()
            }
        }
        (writers + switcher).forEach { it.join() }
        recorder.disconnect()
        store.compressFinished()
        // Nada a medias, nada repetido, y nunca dos grabaciones abiertas juntas.
        val saved = names().filter { it.startsWith("nmea-") }.flatMap { name ->
            java.util.zip.GZIPInputStream(File(dir, name).inputStream()).bufferedReader().readLines()
        }
        assertTrue("${names()}", names().none { it.endsWith(".txt") || it.endsWith(".partial") })
        assertEquals(saved.size, saved.toSet().size)
        assertTrue(saved.all { Regex("""2026-12-26 12:00:00\.000 linea \d-\d+""").matches(it) })
        assertEquals(names().count { it.startsWith("nmea-") }, names().count { it.startsWith("datos-") })
    }
}
