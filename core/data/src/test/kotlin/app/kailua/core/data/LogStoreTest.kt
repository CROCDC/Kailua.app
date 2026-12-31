package app.kailua.core.data

import app.kailua.core.data.logs.LogStore
import app.kailua.core.domain.BoatState
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.Measurement
import app.kailua.core.domain.RawLine
import app.kailua.core.domain.logs.LogFile
import app.kailua.core.nmea.GeoPoint
import app.kailua.core.testing.WIND
import org.junit.Assert.assertEquals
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
import java.util.zip.GZIPInputStream

class LogStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val now = Instant.parse("2026-12-26T15:00:00.250Z")
    private val zone = ZoneId.of("America/Argentina/Buenos_Aires")
    private val dir by lazy { File(folder.root, "registros") }
    private val store by lazy { LogStore(dir, { now }, zone) }

    private fun text(name: String) = File(dir, name).readText()
    private fun <T : Any> at(ms: Long, value: T) = Measurement(value, ms, DataSource.LIVE)

    @Test
    fun `graba con la hora local, y cada linea queda en disco al momento`() {
        val log = store.record()
        log.append(RawLine(now, "# Conectado"))
        log.append(RawLine(now.plusMillis(100), WIND))
        assertEquals(setOf("nmea-2026-12-26_12-00-00.txt", "datos-2026-12-26_12-00-00.csv"), log.saved)
        assertEquals(
            "2026-12-26 12:00:00.250 # Conectado\n2026-12-26 12:00:00.350 $WIND\n",
            text("nmea-2026-12-26_12-00-00.txt"),
        )
        log.close()
    }

    @Test
    fun `la planilla deja vacio lo que no vale, y marca el hueco una sola vez`() {
        val log = store.record()
        val boat = BoatState(
            nowMs = 5_000,
            position = at(5_000, GeoPoint(-34.675, -57.9208333)),
            sog = at(5_000, 5.04),
            cog = at(5_000, 90.0),
            aws = at(1_000, 12.0), // 4 s: viejo
            pressureHpa = at(5_000, 1010.09),
        )
        log.append(now, BoatState()) // todavía no llegó nada
        log.append(now, boat)
        log.append(now.plusSeconds(1), BoatState())
        log.append(now.plusSeconds(2), BoatState())
        log.close()
        assertEquals(
            """
            hora,latitud,longitud,sog_kn,cog_grados,aws_kn,awa_grados,tws_est_kn,twa_est_grados,twd_est_grados,vmg_est_kn,temperatura_c,humedad_pct,presion_hpa
            2026-12-26T12:00:00.250-03:00,-34.675000,-57.920833,5.0,90.0,,,,,,,,,1010.1
            2026-12-26T12:00:01.250-03:00,,,,,,,,,,,,,

            """.trimIndent(),
            text("datos-2026-12-26_12-00-00.csv"),
        )
    }

    @Test
    fun `lo terminado se comprime sin perder una linea, lo que se graba no`() {
        val finished = store.record()
        repeat(500) { finished.append(RawLine(now, WIND)) }
        finished.close()
        val name = "nmea-2026-12-26_12-00-00.txt"
        val content = text(name)
        File(dir, name).setLastModified(1_000_000)
        val current = store.record()
        val before = store.changes.value
        store.compressFinished()
        assertEquals("avisa que cambió lo guardado", before + 1, store.changes.value)
        store.compressFinished()
        assertEquals(before + 1, store.changes.value)
        val names = dir.list()!!.toSet()
        assertEquals(
            setOf("$name.gz", "datos-2026-12-26_12-00-00.csv", "nmea-2026-12-26_12-00-00-2.txt", "datos-2026-12-26_12-00-00-2.csv"),
            names,
        )
        val compressed = store.list().single { it.name.endsWith(".gz") }
        assertEquals(content, GZIPInputStream(store.file(compressed).inputStream()).bufferedReader().readText())
        assertEquals(1_000_000, compressed.modifiedMs)
        assertEquals("application/gzip", compressed.mimeType)
        assertTrue(compressed.bytes * 5 < content.length)
        current.close()
    }

    @Test
    fun `lo que se comprimio con la lista en pantalla se encuentra igual, y se borra`() {
        store.record().close()
        val shown = store.list().single { !it.isTrack } // con el nombre de antes de comprimir
        store.compressFinished()
        assertEquals("nmea-2026-12-26_12-00-00.txt.gz", store.file(shown).name)
        store.delete(shown)
        assertEquals(listOf("datos-2026-12-26_12-00-00.csv"), store.list().map { it.name })
    }

    @Test
    fun `lo que se esta grabando no se borra ni se comprime hasta terminarlo`() {
        val log = store.record()
        log.append(RawLine(now, WIND))
        val files = store.list()
        val before = store.changes.value
        files.forEach(store::delete)
        store.compressFinished()
        assertEquals(files.map { it.name }, store.list().map { it.name })
        assertEquals(before, store.changes.value)
        log.append(RawLine(now, WIND))
        assertEquals("se sigue escribiendo en el mismo archivo", 2, text("nmea-2026-12-26_12-00-00.txt").lines().size - 1)
        log.close()
        assertEquals("terminar también es un cambio", before + 1, store.changes.value)
        store.list().forEach(store::delete)
        assertTrue(store.list().isEmpty())
        assertEquals(before + 3, store.changes.value)
    }

    @Test
    fun `si no se puede comprimir queda el original`() {
        store.record().close()
        File(dir, "nmea-2026-12-26_12-00-00.txt.partial").mkdirs() // como si no se pudiera escribir
        store.compressFinished()
        assertTrue(File(dir, "nmea-2026-12-26_12-00-00.txt").exists())
    }

    @Test
    fun `dos en el mismo segundo no se pisan, y cada una lleva su par`() {
        store.record().close()
        assertEquals(setOf("nmea-2026-12-26_12-00-00-2.txt", "datos-2026-12-26_12-00-00-2.csv"), store.record().saved)
        // Aunque de la primera quede un solo archivo, y comprimido.
        store.compressFinished()
        store.delete(LogFile("datos-2026-12-26_12-00-00.csv", 0, 0))
        store.delete(LogFile("datos-2026-12-26_12-00-00-2.csv", 0, 0)) // se está grabando: no se va
        assertEquals(setOf("nmea-2026-12-26_12-00-00-3.txt", "datos-2026-12-26_12-00-00-3.csv"), store.record().saved)
    }

    @Test
    fun `lista del mas nuevo al mas viejo, y borra`() {
        assertTrue(store.list().isEmpty())
        val old = store.file(store.import("viejo", WIND.byteInputStream())).apply { setLastModified(1_000) }
        val recent = store.file(store.import("x", WIND.byteInputStream())).apply { setLastModified(5_000) }
        assertEquals(listOf(recent, old), store.list().map(store::file))
        assertEquals(WIND.length.toLong(), store.list().first().bytes)
        val before = store.changes.value
        store.delete(store.list().first())
        assertEquals(listOf(old), store.list().map(store::file))
        store.delete(LogFile("no-existe.txt", 0, 0))
        assertEquals("solo avisa si borró", before + 1, store.changes.value)
    }

    @Test
    fun `importa con un nombre seguro`() {
        assertEquals("importado-_registro_19_12.txt", store.import("../registro 19:12.log", WIND.byteInputStream()).name)
        assertEquals("importado-registro.txt", store.import(".txt", WIND.byteInputStream()).name)
        assertEquals("importado-registro-2.txt", store.import("registro.log", WIND.byteInputStream()).name)
        assertEquals(3, store.list().size)
        assertEquals(3, store.changes.value)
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
        val blocked = LogStore(folder.newFile("no-es-carpeta"), { now }, zone)
        val log = blocked.record()
        log.append(RawLine(now, WIND))
        log.append(now, BoatState())
        assertTrue("no puede decir que graba", log.saved.isEmpty())
        log.close()
        assertTrue(blocked.list().isEmpty())
    }
}
