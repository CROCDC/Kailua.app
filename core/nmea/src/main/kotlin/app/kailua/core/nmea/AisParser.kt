package app.kailua.core.nmea

/** Lee de un mensaje AIS quién habla y dónde está. El contenido viene de a seis bits por letra. */
internal object AisParser {

    /** Null si no es un mensaje, o si es la continuación de uno: quién habla viene en la primera parte. */
    fun parse(type: String, fields: List<String>): AisReport? {
        if ((type != "VDM" && type != "VDO") || fields.size < 5 || fields[1] != "1") return null
        val bits = bits(fields[4]) ?: return null
        val kind = bits.number(0, 6) ?: return null
        val mmsi = bits.number(8, 30) ?: return null
        return AisReport(
            own = type == "VDO",
            mmsi = mmsi,
            position = when (kind) {
                in CLASS_A -> bits.position(61)
                in CLASS_B -> bits.position(57)
                else -> null
            },
            channel = fields[3].ifEmpty { null },
        )
    }

    private fun bits(payload: String): String? = buildString {
        for (letter in payload) {
            val value = (letter.code - 48).let { if (it > 40) it - 8 else it }
            if (value !in 0..63) return null
            append(value.toString(2).padStart(6, '0'))
        }
    }

    private fun String.number(from: Int, length: Int): Int? = if (this.length < from + length) null else substring(from, from + length).toInt(2)

    /** En complemento a dos. */
    private fun String.signed(from: Int, length: Int): Int? = number(from, length)?.let { if (it >= 1 shl (length - 1)) it - (1 shl length) else it }

    /** Longitud y latitud seguidas, en diezmilésimas de minuto. 181 y 91 grados son «no sé». */
    private fun String.position(from: Int): GeoPoint? {
        val longitude = (signed(from, 28) ?: return null) / UNITS_PER_DEGREE
        val latitude = (signed(from + 28, 27) ?: return null) / UNITS_PER_DEGREE
        return if (longitude in -180.0..180.0 && latitude in -90.0..90.0) GeoPoint(latitude, longitude) else null
    }

    private val CLASS_A = 1..3
    private val CLASS_B = 18..19
    private const val UNITS_PER_DEGREE = 600_000.0
}
