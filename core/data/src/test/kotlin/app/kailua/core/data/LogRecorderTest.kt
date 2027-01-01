package app.kailua.core.data

import app.kailua.core.data.logs.LogRecorder
import app.kailua.core.data.logs.LogStore
import app.kailua.core.domain.BoatState
import app.kailua.core.domain.RawLine
import app.kailua.core.testing.WIND
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.GZIPInputStream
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
    fun `sin conexion al barco no hay nada que grabar ni que cortar`() {
        recorder.cut()
        recorder.append(line(WIND))
        recorder.append(now.get(), BoatState())
        recorder.disconnect()
        assertTrue(recorder.saved.isEmpty())
        assertTrue(names().isEmpty())
    }

    @Test
    fun `graba sola al conectar, y una sola por mas que se conecte otra vez`() {
        recorder.connect()
        recorder.connect()
        assertEquals(setOf("nmea-2026-12-26_12-00-00.txt", "datos-2026-12-26_12-00-00.csv"), names())
        assertEquals(names(), recorder.saved)
        recorder.disconnect()
        assertTrue(recorder.saved.isEmpty())
    }

    @Test
    fun `cortarla cierra una y abre la siguiente, sin quedarse nunca sin grabar`() {
        recorder.connect()
        recorder.append(line("PRIMERA"))
        now.set(now.get().plusSeconds(60))
        recorder.cut()
        assertEquals(setOf("nmea-2026-12-26_12-01-00.txt", "datos-2026-12-26_12-01-00.csv"), recorder.saved)
        recorder.append(line("SEGUNDA"))
        recorder.append(now.get(), BoatState())
        recorder.disconnect()

        assertEquals("2026-12-26 12:00:00.000 PRIMERA\n", File(dir, "nmea-2026-12-26_12-00-00.txt").readText())
        assertEquals("2026-12-26 12:01:00.000 SEGUNDA\n", File(dir, "nmea-2026-12-26_12-01-00.txt").readText())
        assertEquals(4, names().size)
    }

    @Test
    fun `con todos apurados a la vez no se pierde ni se repite una linea`() {
        recorder.connect()
        val writers = (1..4).map { writer ->
            thread { repeat(500) { recorder.append(line("linea $writer-$it")) } }
        }
        val cutter = thread {
            repeat(20) {
                recorder.cut()
                store.compressFinished()
                assertEquals("nunca sin grabar, nunca dos", 2, recorder.saved.size)
            }
        }
        (writers + cutter).forEach { it.join() }
        recorder.disconnect()
        store.compressFinished()
        assertTrue("${names()}", names().none { it.endsWith(".txt") || it.endsWith(".partial") })
        val saved = names().filter { it.startsWith("nmea-") }.flatMap { name ->
            GZIPInputStream(File(dir, name).inputStream()).bufferedReader().readLines()
        }
        assertEquals(2_000, saved.size)
        assertEquals(2_000, saved.toSet().size)
        assertTrue(saved.all { Regex("""2026-12-26 12:00:00\.000 linea \d-\d+""").matches(it) })
        assertEquals("21 grabaciones, cada una con su planilla", 21, names().count { it.startsWith("datos-") })
        assertEquals(21, names().count { it.startsWith("nmea-") })
    }
}
