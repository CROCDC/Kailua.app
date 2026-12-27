package app.kailua.core.nmea

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class NmeaParserTest {

    private fun sentence(line: String) = (NmeaParser.parse(line) as ParseResult.Valid).sentence

    /** Arma la frase con su checksum: para probar campos, no sumas. */
    private fun signed(body: String) = "$" + body + "*%02X".format(NmeaParser.checksum(body))

    private fun wind(body: String) = sentence(signed(body)) as ApparentWind
    private fun fix(body: String) = sentence(signed(body)) as PositionFix

    // --- Frases medidas a bordo ---

    @Test
    fun `sin viento no hay angulo, aunque la frase traiga uno`() {
        assertEquals(ApparentWind(null, 0.0), sentence("\$WIMWV,0,R,0.0,M,A*3E"))
        assertEquals(ApparentWind(null, 0.0), sentence("\$WIMWV,206,R,0.0,M,A*3A"))
    }

    @Test
    fun `el viento pasa de metros por segundo a nudos`() {
        val starboard = sentence("\$WIMWV,45,R,6.2,M,A*0B") as ApparentWind
        assertEquals(45.0, starboard.angleDeg!!, 0.0)
        assertEquals(12.05, starboard.speedKnots, 0.005)

        val port = sentence("\$WIMWV,315,R,6.2,M,A*3D") as ApparentWind
        assertEquals(315.0, port.angleDeg!!, 0.0)
    }

    @Test
    fun `RMC valido`() {
        val fix = sentence("\$GNRMC,150000.00,A,3427.416,S,05830.419,W,5.0,90.0,261226,,,A*77") as PositionFix
        assertEquals(LocalDateTime.of(2026, 12, 26, 15, 0), fix.timeUtc)
        assertEquals(-34.45693, fix.position!!.latitude, 0.000005)
        assertEquals(-58.50698, fix.position.longitude, 0.000005)
        assertEquals(5.0, fix.sogKnots!!, 0.0)
        assertEquals(90.0, fix.cogDeg!!, 0.0)
    }

    @Test
    fun `RMC sin posicion conserva la hora`() {
        assertEquals(
            PositionFix(LocalDateTime.of(2026, 12, 26, 15, 0), null, null, null),
            sentence("\$GNRMC,150000.00,V,,,,,,,261226,,,N*64"),
        )
    }

    @Test
    fun `XDR de temperatura y presion`() {
        val air = sentence("\$WIXDR,C,28.4,C,3,P,101009,P,4*4E") as Atmosphere
        assertEquals(28.4, air.temperatureC!!, 0.0)
        assertEquals(1010.09, air.pressureHpa!!, 0.001)
        assertNull(air.humidityPercent)
    }

    // --- Checksum y encuadre ---

    @Test
    fun `un checksum que no coincide se descarta`() {
        assertEquals(ParseResult.BadChecksum, NmeaParser.parse("\$WIMWV,45,R,6.3,M,A*0B"))
    }

    @Test
    fun `sin checksum, o con uno ilegible, tambien`() {
        assertEquals(ParseResult.BadChecksum, NmeaParser.parse("\$WIMWV,45,R,6.2,M,A"))
        assertEquals(ParseResult.BadChecksum, NmeaParser.parse("\$WIMWV,45,R,6.2,M,A*"))
        assertEquals(ParseResult.BadChecksum, NmeaParser.parse("\$WIMWV,45,R,6.2,M,A*ZZ"))
        assertEquals(ParseResult.BadChecksum, NmeaParser.parse("\$WIMWV,45,R,6.2,M,A*0B9"))
    }

    @Test
    fun `lo que no es una frase no es un error de checksum`() {
        assertEquals(ParseResult.NotASentence, NmeaParser.parse(""))
        assertEquals(ParseResult.NotASentence, NmeaParser.parse("Connected to 192.168.4.1"))
    }

    @Test
    fun `se corta el prefijo del log exportado y el fin de linea`() {
        val fix = sentence("[15:00:00.123] \$WIMWV,45,R,6.2,M,A*0B\r\n")
        assertEquals("MWV", fix.type)
    }

    @Test
    fun `el checksum acepta minusculas`() {
        assertEquals("MWV", sentence("\$WIMWV,45,R,6.2,M,A*0b").type)
    }

    // --- Tipos ---

    @Test
    fun `el talker no importa`() {
        assertEquals("RMC", fix("GPRMC,150000.00,A,3427.416,S,05830.419,W,5.0,90.0,261226,,,A").type)
    }

    @Test
    fun `lo que no se usa pasa sin interpretar`() {
        assertEquals(OtherSentence("MDA"), sentence(signed("WIMDA,29.8,I,1.010,B,28.4,C,,,,,,,45.0,T,,M,12.0,N,6.2,M")))
        assertEquals(OtherSentence("GGA"), sentence(signed("GNGGA,150000.00,,,,,0,00,99.99,,,,,,")))
        val ais = "AIVDM,1,1,,A,15M67F0000G?ufbE`FepT@3n00Sa,0"
        assertEquals(OtherSentence("VDM"), sentence("!$ais*%02X".format(NmeaParser.checksum(ais))))
    }

    @Test
    fun `un AIS nunca se confunde con una frase de datos`() {
        val odd = "AIMWV,45,R,6.2,M,A"
        assertEquals(OtherSentence("MWV"), sentence("!$odd*%02X".format(NmeaParser.checksum(odd))))
    }

    // --- MWV ---

    @Test
    fun `otras unidades de viento`() {
        assertEquals(12.0, wind("WIMWV,45,R,12.0,N,A").speedKnots, 0.0)
        assertEquals(10.0, wind("WIMWV,45,R,18.52,K,A").speedKnots, 1e-9)
    }

    @Test
    fun `viento que no es dato`() {
        listOf(
            "WIMWV,45,R,6.2,M,V", // inválido
            "WIMWV,45,T,6.2,M,A", // teórico, no aparente
            "WIMWV,45,R,6.2,X,A", // unidad desconocida
            "WIMWV,45,R,,M,A",
            "WIMWV,45,R,-1,M,A",
            "WIMWV,45,R,NaN,M,A",
            "WIMWV,45",
        ).forEach { assertEquals(it, OtherSentence("MWV"), sentence(signed(it))) }
    }

    @Test
    fun `viento con angulo vacio o imposible conserva la velocidad`() {
        assertNull(wind("WIMWV,,R,6.2,M,A").angleDeg)
        assertNull(wind("WIMWV,400,R,6.2,M,A").angleDeg)
        assertEquals(12.05, wind("WIMWV,,R,6.2,M,A").speedKnots, 0.005)
    }

    // --- RMC ---

    @Test
    fun `RMC con el barco quieto no trae rumbo`() {
        val fix = fix("GNRMC,150000.00,A,3427.416,S,05830.419,W,0.1,,261226,,,A")
        assertEquals(0.1, fix.sogKnots!!, 0.0)
        assertNull(fix.cogDeg)
    }

    @Test
    fun `hemisferios norte y este`() {
        val point = fix("GNRMC,150000,A,3427.416,N,05830.419,E,,,261226,,,A").position!!
        assertEquals(34.45693, point.latitude, 0.000005)
        assertEquals(58.50698, point.longitude, 0.000005)
    }

    @Test
    fun `media posicion no es una posicion`() {
        listOf(
            "GNRMC,150000,A,,S,05830.419,W,5.0,90.0,261226,,,A",
            "GNRMC,150000,A,3427.416,S,,W,5.0,90.0,261226,,,A",
            "GNRMC,150000,A,3427.416,X,05830.419,W,5.0,90.0,261226,,,A",
            "GNRMC,150000,A,3475.000,S,05830.419,W,5.0,90.0,261226,,,A",
            "GNRMC,150000,A,9900.000,S,05830.419,W,5.0,90.0,261226,,,A",
        ).forEach { assertNull(it, fix(it).position) }
    }

    @Test
    fun `hora con decimales y horas imposibles`() {
        fun time(time: String, date: String) = fix("GNRMC,$time,V,,,,,,,$date,,,N").timeUtc
        assertEquals(500_000_000, time("150000.50", "261226")!!.nano)
        assertNull(time("", "261226"))
        assertNull(time("150000.00", ""))
        assertNull(time("990000.00", "261226"))
        assertNull(time("150000.00", "321326"))
        assertNull(time("15xx00.00", "261226"))
        assertNull(time("150000.00", "26xx26"))
        assertNull(time("150000abc", "261226"))
    }

    @Test
    fun `un RMC cortado no rompe nada`() {
        assertEquals(PositionFix(null, null, null, null), fix("GNRMC"))
        assertEquals(PositionFix(null, null, null, null), fix("GNRMC,150000.00,A"))
    }

    // --- XDR ---

    @Test
    fun `la unidad P es por ciento en humedad y pascales en presion`() {
        assertEquals(Atmosphere(humidityPercent = 61.0), sentence(signed("WIXDR,H,61,P,2")))
        assertEquals(Atmosphere(pressureHpa = 1010.0), sentence(signed("WIXDR,P,101000,P,4")))
    }

    @Test
    fun `XDR ignora grupos vacios, incompletos o desconocidos`() {
        assertEquals(
            Atmosphere(temperatureC = 20.0),
            sentence(signed("WIXDR,A,3.0,D,0,H,,P,2,C,20.0,C,3,P,101000")),
        )
        assertEquals("XDR", sentence(signed("WIXDR")).type)
    }
}
