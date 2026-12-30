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

/**
 * `VDM`, lo que el AIS escuchó de otro, o `VDO`, lo propio. Solo lo que sirve para saber si anda.
 *
 * @property mmsi quién lo emitió.
 * @property position null si el mensaje no es de posición, o si el barco no la tenía.
 * @property channel el canal de radio, `A` o `B`. En un `VDO` es null si no salió por radio.
 */
data class AisReport(
    val own: Boolean,
    val mmsi: Int,
    val position: GeoPoint?,
    val channel: String?,
) : NmeaSentence {
    override val type: String get() = if (own) "VDO" else "VDM"
}

/** Frase sana que la app no interpreta: satélites, `MDA`, `MWV` sin validez. */
data class OtherSentence(override val type: String) : NmeaSentence

/** Grados decimales; sur y oeste negativos. */
data class GeoPoint(val latitude: Double, val longitude: Double)
