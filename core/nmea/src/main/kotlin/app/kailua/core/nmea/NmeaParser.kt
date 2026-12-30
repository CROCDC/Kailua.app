package app.kailua.core.nmea

import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

sealed interface ParseResult {
    data class Valid(val sentence: NmeaSentence) : ParseResult

    /** Tenía forma de frase, pero el checksum no coincide o falta. */
    data object BadChecksum : ParseResult

    /** No había ninguna frase en la línea. */
    data object NotASentence : ParseResult
}

/** Convierte líneas en frases. Nunca lanza: una frase rara no puede cortar el flujo. */
object NmeaParser {

    fun parse(line: String): ParseResult {
        // Los logs exportados traen un prefijo antes de la frase.
        val start = line.indexOfFirst { it == '$' || it == '!' }
        if (start < 0) return ParseResult.NotASentence

        val sentence = line.substring(start).trimEnd()
        val star = sentence.lastIndexOf('*')
        if (star < 0) return ParseResult.BadChecksum

        val body = sentence.substring(1, star)
        val expected = sentence.substring(star + 1).takeIf { it.length == 2 }?.toIntOrNull(16)
        if (expected != checksum(body)) return ParseResult.BadChecksum

        val fields = body.split(',')
        val type = fields.first().takeLast(3)
        val parsed = if (sentence[0] == '!') AisParser.parse(type, fields.drop(1)) else interpret(type, fields.drop(1))
        return ParseResult.Valid(parsed ?: OtherSentence(type))
    }

    /** XOR de todo lo que va entre el `$` y el `*`. */
    fun checksum(body: String): Int = body.fold(0) { acc, char -> acc xor char.code }

    private fun interpret(type: String, fields: List<String>): NmeaSentence? = when (type) {
        "MWV" -> apparentWind(fields)
        "RMC" -> positionFix(fields)
        "XDR" -> atmosphere(fields)
        else -> null
    }

    private fun apparentWind(fields: List<String>): ApparentWind? {
        if (fields.getOrNull(1) != "R" || fields.getOrNull(4) != "A") return null
        val knotsPerUnit = when (fields[3]) {
            "M" -> KNOTS_PER_MPS
            "K" -> KNOTS_PER_KMH
            "N" -> 1.0
            else -> return null
        }
        val speed = fields.number(2)?.takeIf { it >= 0 } ?: return null
        val angle = fields.number(0)?.takeIf { it in 0.0..360.0 }
        return ApparentWind(
            angleDeg = angle?.takeIf { speed > 0 },
            speedKnots = speed * knotsPerUnit,
        )
    }

    private fun positionFix(fields: List<String>): PositionFix {
        val time = dateTime(date = fields.getOrNull(8), time = fields.getOrNull(0))
        if (fields.getOrNull(1) != "A") return PositionFix(time, null, null, null)

        val latitude = coordinate(fields.getOrNull(2), fields.getOrNull(3), "N", "S", 90.0)
        val longitude = coordinate(fields.getOrNull(4), fields.getOrNull(5), "E", "W", 180.0)
        return PositionFix(
            timeUtc = time,
            position = if (latitude != null && longitude != null) GeoPoint(latitude, longitude) else null,
            sogKnots = fields.number(6)?.takeIf { it >= 0 },
            cogDeg = fields.number(7)?.takeIf { it in 0.0..360.0 },
        )
    }

    /** `ggmm.mmm` (o `gggmm.mmm`): los dos dígitos antes del punto son minutos enteros. */
    private fun coordinate(
        value: String?,
        hemisphere: String?,
        positive: String,
        negative: String,
        limit: Double,
    ): Double? {
        val raw = value?.toFiniteDouble()?.takeIf { it >= 0 } ?: return null
        val sign = when (hemisphere) {
            positive -> 1
            negative -> -1
            else -> return null
        }
        val degrees = (raw / 100).toInt()
        val minutes = raw - degrees * 100
        val decimal = degrees + minutes / 60
        return if (minutes < 60 && decimal <= limit) sign * decimal else null
    }

    private fun dateTime(date: String?, time: String?): LocalDateTime? {
        if (date?.length != 6 || time == null || time.length < 6) return null
        val d = date.chunked(2).map { it.toIntOrNull() ?: return null }
        val t = time.take(6).chunked(2).map { it.toIntOrNull() ?: return null }
        val nanos = time.drop(6).ifEmpty { "0" }.toFiniteDouble()?.let { (it * 1e9).toInt() } ?: return null
        return try {
            LocalDateTime.of(LocalDate.of(2000 + d[2], d[1], d[0]), LocalTime.of(t[0], t[1], t[2], nanos))
        } catch (_: DateTimeException) {
            null
        }
    }

    /**
     * Grupos de cuatro: tipo, valor, unidad, sensor. La unidad `P` sola es ambigua: son
     * por ciento si el tipo es `H` y pascales si el tipo es `P`.
     */
    private fun atmosphere(fields: List<String>): Atmosphere =
        fields.chunked(4).filter { it.size == 4 }.fold(Atmosphere()) { acc, group ->
            val value = group.number(1) ?: return@fold acc
            when (group[0] to group[2]) {
                "C" to "C" -> acc.copy(temperatureC = value)
                "H" to "P" -> acc.copy(humidityPercent = value)
                "P" to "P" -> acc.copy(pressureHpa = value / 100)
                else -> acc
            }
        }

    private fun List<String>.number(index: Int): Double? = getOrNull(index)?.toFiniteDouble()

    /** `toDouble` acepta "NaN" e "Infinity"; acá ninguno de los dos es un dato. */
    private fun String.toFiniteDouble(): Double? = toDoubleOrNull()?.takeIf { it.isFinite() }

    private const val KNOTS_PER_MPS = 3600.0 / 1852.0
    private const val KNOTS_PER_KMH = 1.0 / 1.852
}
