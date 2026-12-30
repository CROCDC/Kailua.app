package app.kailua.core.data

import app.kailua.core.data.logs.LogStore
import app.kailua.core.domain.RawLine
import app.kailua.core.domain.logs.LogFile
import app.kailua.core.testing.WIND
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.Instant
import java.time.ZoneId

class LogStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val now = Instant.parse("2026-12-26T15:00:00.250Z")
    private val zone = ZoneId.of("America/Argentina/Buenos_Aires")
    private val dir by lazy { File(folder.root, "registros") }
    private val store by lazy { LogStore(dir, { now }, zone) }

    @Test
    fun `graba con la hora local, y cada linea queda en disco al momento`() {
        val log = store.create()
        log.append(RawLine(now, "# Conectado"))
        log.append(RawLine(now.plusMillis(100), WIND))
        assertEquals("nmea-2026-12-26_12-00-00.txt", log.file.name)
        assertEquals(
            "2026-12-26 12:00:00.250 # Conectado\n2026-12-26 12:00:00.350 $WIND\n",
            log.file.readText(),
        )
        log.close()
    }

    @Test
    fun `dos en el mismo segundo no se pisan`() {
        assertEquals("nmea-2026-12-26_12-00-00.txt", store.create().file.name)
        assertEquals("nmea-2026-12-26_12-00-00-2.txt", store.create().file.name)
    }

    @Test
    fun `lista del mas nuevo al mas viejo, y borra`() {
        assertTrue(store.list().isEmpty())
        val old = store.create().file.apply { setLastModified(1_000) }
        val recent = store.file(store.import("x", WIND.byteInputStream())).apply { setLastModified(5_000) }
        assertEquals(listOf(recent, old), store.list().map(store::file))
        assertEquals(WIND.length.toLong(), store.list().first().bytes)
        store.delete(store.list().first())
        assertEquals(listOf(old), store.list().map(store::file))
    }

    @Test
    fun `importa con un nombre seguro`() {
        assertEquals("importado-_registro_19_12.txt", store.import("../registro 19:12.log", WIND.byteInputStream()).name)
        assertEquals("importado-registro.txt", store.import(".txt", WIND.byteInputStream()).name)
        assertEquals(2, store.list().size)
        assertEquals("ni un nombre raro sale de la carpeta", File(dir, "ajustes"), store.file(LogFile("../ajustes", 0, 0)))
    }

    @Test
    fun `una importacion cortada no deja nada`() {
        val broken = object : InputStream() {
            override fun read(): Int = throw IOException("se cortó")
        }
        assertThrows(IOException::class.java) { store.import("a", broken) }
        assertTrue(store.list().isEmpty())
    }

    @Test
    fun `si no se puede escribir, sigue sin romper`() {
        val log = LogStore(folder.newFile("no-es-carpeta"), { now }, zone).create()
        log.append(RawLine(now, WIND))
        log.close()
        assertFalse(log.file.exists())
    }
}
