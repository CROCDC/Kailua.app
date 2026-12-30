package app.kailua.core.domain.trips

import app.kailua.core.nmea.GeoPoint

/** Más lento que esto es estar quieto: el GPS nunca marca cero justo. */
internal const val RESTING_KNOTS = 0.5

/**
 * Las amarras que se aprenden de las salidas: donde el barco estaba quieto al empezar o al terminar.
 *
 * @receiver la primera y la última muestra con posición de cada salida.
 */
fun List<Sample>.berths(): List<GeoPoint> = filter { it.sogKnots != null && it.sogKnots < RESTING_KNOTS }
    .mapNotNull { it.position }
    .fold(emptyList()) { known, place -> if (known.any { milesBetween(it, place) < SAME_MILES }) known else known + place }

private const val SAME_MILES = 0.05
