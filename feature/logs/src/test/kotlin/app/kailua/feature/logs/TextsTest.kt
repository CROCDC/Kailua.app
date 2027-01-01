package app.kailua.feature.logs

import app.kailua.core.domain.logs.LogFile
import app.kailua.core.domain.logs.LogRecording
import app.kailua.core.domain.logs.recordings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class TextsTest {

    private val zone = ZoneId.of("America/Argentina/Buenos_Aires")
    private fun at(hour: Int, minute: Int, day: Int = 26) =
        LocalDateTime.of(2026, 12, day, hour, minute, 10).atZone(zone).toInstant().toEpochMilli()

    private val nmea = LogFile("nmea-2026-12-26_14-32-10.txt.gz", 1_900_000, at(16, 10))
    private val track = LogFile("datos-2026-12-26_14-32-10.csv", 200_000, at(16, 10))
    private val recording = listOf(nmea, track).recordings().single()

    @Test
    fun `una grabacion terminada dice cuando empezo, hasta cuando y cuanto duro`() {
        assertEquals("Sábado 26 de diciembre, 14:32", recording.title(isRecording = false))
        assertEquals("Hasta las 16:10 · 1 h 38 min", recording.span(isRecording = false, zone))
        assertEquals("2,1 MB · NMEA y planilla", recording.contents("2,1 MB"))
    }

    @Test
    fun `la que se esta grabando dice desde que hora, y el dia`() {
        assertEquals("Grabando desde las 14:32", recording.title(isRecording = true))
        assertEquals("Sábado 26 de diciembre", recording.span(isRecording = true, zone))
    }

    @Test
    fun `si paso la medianoche, la duracion lo aclara`() {
        val long = listOf(nmea.copy(modifiedMs = at(2, 10, day = 27))).recordings().single()
        assertEquals("Hasta las 02:10 · 11 h 38 min", long.span(isRecording = false, zone))
        assertEquals("1,9 MB · solo el NMEA", long.contents("1,9 MB"))
        assertEquals("200 kB · solo la planilla", listOf(track).recordings().single().contents("200 kB"))
    }

    @Test
    fun `de uno importado solo se sabe el nombre`() {
        val imported = LogRecording("importado-a.txt", listOf(LogFile("importado-a.txt", 10, 1)))
        assertEquals("importado-a.txt", imported.title(isRecording = false))
        assertNull(imported.span(isRecording = false, zone))
        assertEquals("10 B", imported.contents("10 B"))
        assertEquals("a.txt y b.csv", listOf(LogFile("a.txt", 1, 1), LogFile("b.csv", 1, 1)).names())
    }
}
