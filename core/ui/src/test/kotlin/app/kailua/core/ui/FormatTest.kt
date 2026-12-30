package app.kailua.core.ui

import app.kailua.core.nmea.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class FormatTest {

    @Test
    fun `velocidades con coma y sin cero negativo`() {
        assertEquals("12,1 kn", knots(12.05))
        assertEquals("0,0 kn", knots(-0.04))
        assertEquals("-1,9", decimal(-1.91))
    }

    @Test
    fun `rumbos de tres cifras, que nunca llegan a 360`() {
        assertEquals("007°", bearing(7.2))
        assertEquals("000°", bearing(359.6))
        assertEquals("350°", bearing(-10.0))
    }

    @Test
    fun `angulos con su banda`() {
        assertEquals("45° estribor", sideAngle(45.0))
        assertEquals("45° babor", sideAngle(-45.0))
        assertEquals("0°", sideAngle(-0.4))
        assertEquals("180°", sideAngle(-179.6))
        assertEquals("180°", sideAngle(180.0))
    }

    @Test
    fun `coordenadas en grados y minutos`() {
        assertEquals("34° 40,500' S  57° 55,250' O", coordinates(GeoPoint(-34.675, -57.9208333)))
        assertEquals("35° 00,000' N  0° 30,000' E", coordinates(GeoPoint(34.9999999, 0.5)))
    }

    @Test
    fun `las duraciones se leen`() {
        assertEquals(
            listOf("0 s", "59 s", "1 min", "59 min", "1 h 00 min", "26 h 05 min"),
            listOf(-5L, 59L, 60L, 3599L, 3600L, 93_900L).map { duration(it * 1000) },
        )
        assertEquals(
            listOf("59 s", "59 min", "1 h 00", "26 h 05"),
            listOf(59L, 3599L, 3600L, 93_900L).map { shortDuration(it * 1000) },
        )
    }

    @Test
    fun `la hora dice de que dia es`() {
        val now = Instant.parse("2026-12-30T16:00:00Z").toEpochMilli()
        fun text(hours: Int) = clockText(now + hours * 3_600_000L, now, ZoneId.of("America/Argentina/Buenos_Aires"))
        assertEquals("15:00", text(2))
        assertEquals("mañana 01:00", text(12))
        assertEquals("01/01 01:00", text(36))
    }
}
