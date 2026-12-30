package app.kailua.core.domain

import app.kailua.core.nmea.GeoPoint
import java.time.LocalDateTime

/** De dónde sale un dato. Lo que no sea [LIVE] nunca alimenta la polar. */
enum class DataSource { LIVE, REPLAY, SIMULATOR }

enum class Quality { MEASURED, ESTIMATED }

/** A los 3 s sin dato se ve viejo; a los 6 deja de existir. */
object Expiry {
    const val STALE_MS = 3_000L
    const val EXPIRED_MS = 6_000L
}

/** Una medición. [atMs] es del reloj monótono del equipo, el mismo de [BoatState.nowMs]. */
data class Measurement<out T : Any>(
    val value: T,
    val atMs: Long,
    val source: DataSource,
    val quality: Quality = Quality.MEASURED,
) {
    fun isExpired(nowMs: Long): Boolean = nowMs - atMs >= Expiry.EXPIRED_MS
}

/**
 * El barco en un instante. Un campo en null es "no se sabe": acá nunca hay un dato vencido,
 * así que ningún módulo puede mostrarlo como actual.
 *
 * Velocidades en nudos y ángulos en grados. AWA y TWA van de −180 a 180, positivos a estribor.
 */
data class BoatState(
    val nowMs: Long = 0,
    val gpsTimeUtc: Measurement<LocalDateTime>? = null,
    val position: Measurement<GeoPoint>? = null,
    val sog: Measurement<Double>? = null,
    val cog: Measurement<Double>? = null,
    val awa: Measurement<Double>? = null,
    val aws: Measurement<Double>? = null,
    val awsMean: Measurement<Double>? = null,
    val awsGust: Measurement<Double>? = null,
    val tws: Measurement<Double>? = null,
    val twa: Measurement<Double>? = null,
    val twd: Measurement<Double>? = null,
    val vmg: Measurement<Double>? = null,
    val temperatureC: Measurement<Double>? = null,
    val humidityPercent: Measurement<Double>? = null,
    val pressureHpa: Measurement<Double>? = null,
) {
    fun isStale(measurement: Measurement<*>): Boolean = nowMs - measurement.atMs >= Expiry.STALE_MS
}
