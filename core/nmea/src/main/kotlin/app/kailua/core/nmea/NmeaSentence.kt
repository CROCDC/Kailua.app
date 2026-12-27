package app.kailua.core.nmea

import java.time.LocalDateTime

/** Una frase con checksum válido, ya interpretada. */
sealed interface NmeaSentence {
    /** Las últimas tres letras del encabezado ("MWV"): el talker cambia según el equipo. */
    val type: String
}

/**
 * `MWV` con referencia `R`.
 *
 * @property angleDeg de 0 a 360 desde la proa, o null si no significa nada: con viento 0 el
 *   anemómetro deja clavado el último ángulo que midió.
 */
data class ApparentWind(
    val angleDeg: Double?,
    val speedKnots: Double,
) : NmeaSentence {
    override val type: String get() = "MWV"
}

/** `RMC`. Los campos vacíos son normales: sin posición, o sin COG con el barco quieto. */
data class PositionFix(
    val timeUtc: LocalDateTime?,
    val position: GeoPoint?,
    val sogKnots: Double?,
    val cogDeg: Double?,
) : NmeaSentence {
    override val type: String get() = "RMC"
}

/** `XDR`. Solo trae lo que vino en la frase: el equipo reparte las magnitudes en dos. */
data class Atmosphere(
    val temperatureC: Double? = null,
    val pressureHpa: Double? = null,
    val humidityPercent: Double? = null,
) : NmeaSentence {
    override val type: String get() = "XDR"
}

/** Frase sana que la app no interpreta: AIS, satélites, `MDA`, `MWV` sin validez. */
data class OtherSentence(override val type: String) : NmeaSentence

/** Grados decimales; sur y oeste negativos. */
data class GeoPoint(val latitude: Double, val longitude: Double)
