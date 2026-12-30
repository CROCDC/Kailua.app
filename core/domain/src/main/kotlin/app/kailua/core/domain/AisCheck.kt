package app.kailua.core.domain

import app.kailua.core.nmea.AisReport
import app.kailua.core.nmea.GeoPoint
import app.kailua.core.nmea.NmeaSentence

/**
 * Si el AIS escucha y si emite. No es para ver el tránsito: eso está en la carta.
 *
 * @property ownReports las veces que el equipo informó la posición propia, haya salido o no por radio.
 * @property transmissions las que salieron por radio: el equipo dice en qué canal.
 * @property lastTransmission la última de ésas.
 */
data class AisCheck(
    private val vessels: Map<Int, Long> = emptyMap(),
    val ownReports: Int = 0,
    val transmissions: Int = 0,
    val lastTransmission: Transmission? = null,
) {
    data class Transmission(val atMs: Long, val position: GeoPoint, val channel: String)

    /** Barcos distintos desde que se abrió la conexión. */
    val heard: Int get() = vessels.size

    /** Los que se escucharon hace poco. Uno fondeado puede hablar cada varios minutos. */
    fun heardLately(nowMs: Long): Int = vessels.values.count { nowMs - it <= LATELY_MS }

    fun accept(sentence: NmeaSentence, nowMs: Long): AisCheck = when {
        sentence !is AisReport -> this
        !sentence.own -> if (sentence.mmsi in VESSELS) copy(vessels = vessels + (sentence.mmsi to nowMs)) else this
        else -> ownReport(sentence, nowMs)
    }

    private fun ownReport(report: AisReport, nowMs: Long): AisCheck {
        val position = report.position ?: return this
        val channel = report.channel ?: return copy(ownReports = ownReports + 1)
        return copy(
            ownReports = ownReports + 1,
            transmissions = transmissions + 1,
            lastTransmission = Transmission(nowMs, position, channel),
        )
    }

    companion object {
        const val LATELY_MS = 10 * 60_000L

        /** Las boyas, las estaciones costeras y las balizas usan otros números. */
        private val VESSELS = 200_000_000..799_999_999
    }
}
