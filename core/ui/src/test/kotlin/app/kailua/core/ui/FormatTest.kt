package app.kailua.core.ui

import app.kailua.core.nmea.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Test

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
        assertEquals("34° 27,416' S  58° 30,419' O", coordinates(GeoPoint(-34.4569333, -58.5069833)))
        assertEquals("35° 00,000' N  0° 30,000' E", coordinates(GeoPoint(34.9999999, 0.5)))
    }
}
