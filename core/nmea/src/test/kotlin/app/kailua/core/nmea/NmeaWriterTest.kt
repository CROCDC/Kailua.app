package app.kailua.core.nmea

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class NmeaWriterTest {

    private val time = LocalDateTime.of(2026, 12, 26, 15, 0)

    @Test
    fun `escribe las mismas frases que manda el equipo`() {
        assertEquals("\$WIMWV,45,R,6.2,M,A*0B", NmeaWriter.mwv(45, 6.2))
        assertEquals("\$WIXDR,C,28.4,C,3,P,101009,P,4*4E", NmeaWriter.xdr(28.4, 1010.09))
        assertEquals(
            "\$GNRMC,150000.00,A,3427.416,S,05830.419,W,5.0,90.0,261226,,,A*77",
            NmeaWriter.rmc(time, GeoPoint(-(34 + 27.416 / 60), -(58 + 30.419 / 60)), 5.0, 90.0),
        )
    }

    @Test
    fun `lo que escribe se vuelve a leer`() {
        val point = GeoPoint(34.9999999, 58.5) // al redondear pasa a 35° justos
        val fix = (NmeaParser.parse(NmeaWriter.rmc(time, point, 6.5, 359.9)) as ParseResult.Valid).sentence as PositionFix
        assertEquals(35.0, fix.position!!.latitude, 1e-9)
        assertEquals(58.5, fix.position.longitude, 1e-9)
        val air = (NmeaParser.parse(NmeaWriter.xdrHumidity(61)) as ParseResult.Valid).sentence as Atmosphere
        assertEquals(61.0, air.humidityPercent!!, 0.0)
    }
}
