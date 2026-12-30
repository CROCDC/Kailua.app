package app.kailua.core.domain.trips

import app.kailua.core.domain.TrueWind
import app.kailua.core.domain.averageTrueWind
import app.kailua.core.nmea.GeoPoint
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Más que esto sin muestras es un hueco. */
const val GAP_MS = 6_000L

/** Quieto, el SOG del GPS nunca da cero: sumarlo inventaría millas. */
private const val STILL_KNOTS = 0.3

private const val SMOOTHING_MS = 10_000L
private const val MS_PER_HOUR = 3_600_000.0
private const val EARTH_RADIUS_MILES = 3440.065

/**
 * Una muestra con lo que se deriva de ella y de los 10 segundos previos.
 *
 * @property sogKnots suavizado. La muestra cruda sigue en [sample].
 * @property afterGap si antes falta un rato: no se puede unir con la anterior.
 */
data class TrackPoint(
    val sample: Sample,
    val rig: Rig,
    val sogKnots: Double?,
    val trueWind: TrueWind?,
    val afterGap: Boolean,
)

/** Distancia por el camino más corto, en millas. */
fun milesBetween(a: GeoPoint, b: GeoPoint): Double {
    val dLat = Math.toRadians(b.latitude - a.latitude)
    val dLon = Math.toRadians(b.longitude - a.longitude)
    val h = sin(dLat / 2).let { it * it } +
        cos(Math.toRadians(a.latitude)) * cos(Math.toRadians(b.latitude)) * sin(dLon / 2).let { it * it }
    return 2 * EARTH_RADIUS_MILES * asin(min(1.0, sqrt(h)))
}

/**
 * Lo navegado entre dos muestras. Sale del SOG, que es más fiel que unir posiciones: el temblor del
 * GPS alargaría el camino. En un hueco solo queda la línea recta, que es lo mínimo que se navegó.
 */
fun milesBetween(from: Sample, to: Sample): Double {
    val elapsedMs = to.atMs - from.atMs
    val sogs = listOfNotNull(from.sogKnots, to.sogKnots)
    if (elapsedMs <= GAP_MS && sogs.isNotEmpty()) {
        return sogs.average().let { if (it < STILL_KNOTS) 0.0 else it * elapsedMs / MS_PER_HOUR }
    }
    val start = from.position ?: return 0.0
    val end = to.position ?: return 0.0
    return milesBetween(start, end)
}

/** Recorre la salida una sola vez, aunque dure muchas horas. */
fun TripRecord.track(alignmentDeg: Double): List<TrackPoint> {
    val changes = events.sortedBy { it.atMs }
    var nextChange = 0
    var rig = Rig()
    var windowStart = 0
    return samples.mapIndexed { index, sample ->
        while (nextChange < changes.size && changes[nextChange].atMs <= sample.atMs) rig += changes[nextChange++]
        val afterGap = index > 0 && sample.atMs - samples[index - 1].atMs > GAP_MS
        if (afterGap) windowStart = index
        while (sample.atMs - samples[windowStart].atMs >= SMOOTHING_MS) windowStart++
        val window = samples.subList(windowStart, index + 1)
        TrackPoint(sample, rig, smoothedSog(sample, window), windOf(sample, window, alignmentDeg), afterGap)
    }
}

private fun smoothedSog(sample: Sample, window: List<Sample>): Double? =
    sample.sogKnots?.let { window.mapNotNull(Sample::sogKnots).average() }

private fun windOf(sample: Sample, window: List<Sample>, alignmentDeg: Double): TrueWind? {
    if (sample.awsKnots == null || sample.sogKnots == null) return null
    return averageTrueWind(
        awaDeg = window.mapNotNull(Sample::awaDeg),
        awsKnots = window.mapNotNull(Sample::awsKnots),
        sogKnots = window.mapNotNull(Sample::sogKnots),
        cogDeg = window.mapNotNull(Sample::cogDeg),
        alignmentDeg = alignmentDeg,
    )
}
