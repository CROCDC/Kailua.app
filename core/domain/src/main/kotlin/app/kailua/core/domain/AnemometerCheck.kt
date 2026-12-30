package app.kailua.core.domain

import app.kailua.core.nmea.ApparentWind
import app.kailua.core.nmea.Atmosphere
import app.kailua.core.nmea.NmeaSentence
import app.kailua.core.nmea.AisReport
import app.kailua.core.nmea.OtherSentence
import app.kailua.core.nmea.PositionFix

/** Lo que el anemómetro demostró desde que se abrió la conexión. */
data class AnemometerCheck(
    val maxKnots: Double? = null,
    val directionMoved: Boolean = false,
    private val firstAngleDeg: Double? = null,
    private val windMs: Long? = null,
    private val invalidWindMs: Long? = null,
    private val airMs: Long? = null,
    private val otherMs: Long? = null,
) {
    val windArrived: Boolean get() = maxKnots != null
    val speedMeasured: Boolean get() = (maxKnots ?: 0.0) > 0

    fun accept(sentence: NmeaSentence, nowMs: Long): AnemometerCheck = when (sentence) {
        is ApparentWind -> {
            val first = firstAngleDeg ?: sentence.angleDeg
            val angle = sentence.angleDeg
            copy(
                windMs = nowMs,
                maxKnots = maxOf(maxKnots ?: 0.0, sentence.speedKnots),
                firstAngleDeg = first,
                directionMoved = directionMoved ||
                    (first != null && angle != null && angleBetween(first, angle) >= MOVED_DEG),
            )
        }
        is Atmosphere -> copy(airMs = nowMs)
        is PositionFix -> copy(otherMs = nowMs)
        is AisReport -> copy(otherMs = nowMs)
        is OtherSentence -> if (sentence.type == "MWV") copy(invalidWindMs = nowMs) else copy(otherMs = nowMs)
    }

    /** @param connectedMs cuándo se abrió la conexión actual, o null si no hay. */
    fun status(connectedMs: Long?, nowMs: Long): AnemometerStatus {
        fun recent(atMs: Long?) = atMs != null && nowMs - atMs < Expiry.EXPIRED_MS
        return when {
            connectedMs == null -> AnemometerStatus.NO_LINK
            recent(windMs) -> when {
                !speedMeasured -> AnemometerStatus.CALM
                !directionMoved -> AnemometerStatus.STEADY
                else -> AnemometerStatus.WORKING
            }
            recent(connectedMs) -> AnemometerStatus.WAITING
            recent(invalidWindMs) -> AnemometerStatus.INVALID
            recent(airMs) -> AnemometerStatus.AIR_ONLY
            recent(otherMs) -> AnemometerStatus.NO_SIGNAL
            else -> AnemometerStatus.NO_DATA
        }
    }

    private companion object {
        /** Más que el temblor de un sensor quieto. */
        const val MOVED_DEG = 10.0
    }
}

enum class AnemometerStatus {
    /** Sin conexión no se puede saber. */
    NO_LINK,

    /** Recién conectado. */
    WAITING,

    /** Conectado, pero no llega nada de ningún equipo. */
    NO_DATA,

    /** Llegan otros equipos y el anemómetro no: la otra WiFi de a bordo, o el cable. */
    NO_SIGNAL,

    /** Manda temperatura o humedad, pero no viento. */
    AIR_ONLY,

    /** Manda viento marcado como no válido. */
    INVALID,

    /** Manda viento, y siempre fue cero. */
    CALM,

    /** Midió velocidad; la dirección todavía no cambió. */
    STEADY,

    WORKING,
}
