package app.kailua.core.nmea

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AisParserTest {

    private fun parse(body: String): NmeaSentence =
        (NmeaParser.parse("!$body*%02X".format(NmeaParser.checksum(body))) as ParseResult.Valid).sentence

    /** Arma un mensaje campo por campo: cada par es un valor y cuántos bits ocupa. */
    private fun payload(vararg fields: Pair<Int, Int>): String = fields
        .joinToString("") { (value, length) -> (value and ((1L shl length) - 1).toInt()).toString(2).padStart(length, '0') }
        .let { it.padEnd((it.length + 5) / 6 * 6, '0') }
        .chunked(6).joinToString("") { six -> six.toInt(2).let { if (it < 40) it + 48 else it + 56 }.toChar().toString() }

    private fun classB(longitude: Double, latitude: Double, kind: Int = 18) = payload(
        kind to 6, 0 to 2, 701_000_123 to 30, 0 to 8, 50 to 10, 1 to 1,
        Math.round(longitude * 600_000).toInt() to 28, Math.round(latitude * 600_000).toInt() to 27, 0 to 56,
    )

    @Test
    fun `lee un mensaje publicado`() {
        // El ejemplo de la guía de gpsd: 477553000, en Seattle.
        val report = parse("AIVDM,1,1,,B,177KQJ5000G?tO`K>RA1wUbN0TKH,0") as AisReport
        assertEquals(477_553_000, report.mmsi)
        assertEquals(47.582833, report.position!!.latitude, 1e-5)
        assertEquals(-122.345832, report.position.longitude, 1e-5)
        assertEquals("B", report.channel)
        assertEquals("VDM", report.type)
    }

    @Test
    fun `lo propio trae la posicion, y el canal solo si salio por radio`() {
        for (kind in 18..19) {
            val sent = parse("AIVDO,1,1,,A,${classB(-57.92, -34.675, kind)},0") as AisReport
            assertEquals(701_000_123, sent.mmsi)
            assertEquals(-34.675, sent.position!!.latitude, 1e-6)
            assertEquals(-57.92, sent.position.longitude, 1e-6)
            assertEquals("A", sent.channel)
            assertEquals("VDO", sent.type)
        }
        assertNull((parse("AIVDO,1,1,,,${classB(-57.92, -34.675)},0") as AisReport).channel)
    }

    @Test
    fun `sin posicion, o de otra cosa, queda quien habla`() {
        assertNull((parse("AIVDM,1,1,,A,${classB(181.0, 91.0)},0") as AisReport).position)
        assertNull((parse("AIVDM,1,1,,A,${classB(10.0, 91.0)},0") as AisReport).position)
        val name = parse("AIVDM,1,1,,A,${payload(24 to 6, 0 to 2, 701_000_123 to 30, 0 to 122)},0") as AisReport
        assertEquals(701_000_123, name.mmsi)
        assertNull(name.position)
    }

    @Test
    fun `lo cortado, lo ilegible y las continuaciones no rompen`() {
        listOf(
            "AIVDM,2,2,3,B,1@0000000000000,2",
            "AIVDM,1,1,,A,,0",
            "AIVDM,1,1,,A,17,0",
            "AIVDM,1,1,,A,1{7KQJ,0",
            "AIVDM,1,1,,A,1 7KQJ,0",
            "AIVDM,1,1",
        ).forEach { assertEquals(it, OtherSentence("VDM"), parse(it)) }
        assertEquals(OtherSentence("ALR"), parse("AIALR,1,1,,A,17,0"))
        val whole = classB(-57.92, -34.675)
        for (length in 7 until 18) assertNull((parse("AIVDO,1,1,,A,${whole.take(length)},0") as AisReport).position)
    }
}
