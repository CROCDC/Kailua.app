package app.kailua.core.domain.logs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class LogRecordingTest {

    private val noon = LocalDateTime.of(2026, 12, 26, 12, 0, 0)

    @Test
    fun `los dos archivos de una conexion son una sola grabacion, con su hora de inicio`() {
        val nmea = LogFile("nmea-2026-12-26_12-00-00.txt", 2_000, 9_000)
        val track = LogFile("datos-2026-12-26_12-00-00.csv", 500, 8_000)
        val recording = listOf(track, nmea).recordings().single()
        assertEquals("2026-12-26_12-00-00", recording.id)
        assertEquals(noon, recording.started)
        assertEquals("primero el NMEA", listOf(nmea, track), recording.files)
        assertEquals(2_500, recording.bytes)
        assertEquals("lo último que se escribió", 9_000, recording.endedMs)
        assertEquals(nmea, recording.nmea)
        assertTrue(recording.isIn(setOf(track.name)))
        assertFalse(recording.isIn(setOf("otro.txt")))
    }

    @Test
    fun `comprimida sigue siendo la misma, y la segunda del mismo segundo es otra`() {
        val first = listOf(LogFile("nmea-2026-12-26_12-00-00.txt.gz", 1, 1), LogFile("datos-2026-12-26_12-00-00.csv", 1, 1))
        val second = listOf(LogFile("nmea-2026-12-26_12-00-00-2.txt", 1, 5), LogFile("datos-2026-12-26_12-00-00-2.csv", 1, 5))
        val recordings = (first + second).recordings()
        assertEquals("la más nueva primero", listOf("2026-12-26_12-00-00-2", "2026-12-26_12-00-00"), recordings.map { it.id })
        assertEquals(listOf(second, first), recordings.map { it.files })
        assertEquals(listOf(noon, noon), recordings.map { it.started })
    }

    @Test
    fun `lo que no es de una grabacion queda solo y sin hora`() {
        val imported = LogFile("importado-registro.txt", 10, 3)
        val odd = LogFile("nmea-2026-13-45_12-00-00.txt", 10, 2) // con forma de fecha, pero no lo es
        val alone = LogFile("datos-2026-12-26_12-00-00.csv", 10, 1)
        val recordings = listOf(imported, odd, alone).recordings()
        assertEquals(listOf(imported.name, odd.name, "2026-12-26_12-00-00"), recordings.map { it.id })
        assertEquals(listOf(null, null, noon), recordings.map { it.started })
        assertEquals(imported, recordings[0].nmea)
        assertNull("una planilla sola no se reproduce", recordings[2].nmea)
        assertTrue(emptyList<LogFile>().recordings().isEmpty())
    }

    @Test
    fun `los nombres llevan la hora, y un numero si ya hubo otra`() {
        assertEquals(listOf("nmea-2026-12-26_12-00-00.txt", "datos-2026-12-26_12-00-00.csv"), recordingFileNames(noon))
        assertEquals(listOf("nmea-2026-12-26_12-00-00-3.txt", "datos-2026-12-26_12-00-00-3.csv"), recordingFileNames(noon, 3))
        assertEquals(1, recordingFileNames(noon, 3).map { LogFile(it, 0, 0) }.recordings().size)
    }
}
