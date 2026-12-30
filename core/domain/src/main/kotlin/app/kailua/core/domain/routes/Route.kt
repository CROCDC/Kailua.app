package app.kailua.core.domain.routes

import app.kailua.core.domain.trips.milesBetween
import app.kailua.core.nmea.GeoPoint
import kotlin.math.cos
import kotlin.math.hypot

/** @property name como venía en el archivo, o null. */
data class RoutePoint(val position: GeoPoint, val name: String? = null)

/**
 * Una derrota: por dónde se piensa ir, de punto a punto. Se arma en otra app, con la carta a la vista.
 *
 * @property points dos o más, en el orden en que se navegan.
 */
data class Route(val id: Long, val name: String, val points: List<RoutePoint>) {
    val miles: Double get() = points.zipWithNext { from, to -> milesBetween(from.position, to.position) }.sum()
}

/**
 * Una traza navegada tiene un punto por segundo: acá quedan solo los que hacen falta para no apartarse de ella más
 * de [toleranceMiles]. La primera y la última quedan siempre.
 */
fun List<GeoPoint>.simplified(toleranceMiles: Double): List<GeoPoint> {
    if (size < 3) return this
    val keep = BooleanArray(size).also {
        it[0] = true
        it[lastIndex] = true
    }
    // Con una lista de pendientes y no llamándose a sí misma: una traza de un día la haría demasiado honda.
    val pending = ArrayDeque(listOf(0 to lastIndex))
    while (pending.isNotEmpty()) {
        val (from, to) = pending.removeLast()
        val farthest = (from + 1 until to).maxByOrNull { milesToLeg(this[it], this[from], this[to]) } ?: continue
        if (milesToLeg(this[farthest], this[from], this[to]) <= toleranceMiles) continue
        keep[farthest] = true
        pending += from to farthest
        pending += farthest to to
    }
    return filterIndexed { index, _ -> keep[index] }
}

private const val MILES_PER_DEGREE = 60.0

/** Lo que [point] se aparta del tramo. En una zona chica la Tierra se puede tomar como plana. */
private fun milesToLeg(point: GeoPoint, from: GeoPoint, to: GeoPoint): Double {
    val shrink = cos(Math.toRadians(from.latitude))
    fun x(place: GeoPoint) = (place.longitude - from.longitude) * shrink * MILES_PER_DEGREE
    fun y(place: GeoPoint) = (place.latitude - from.latitude) * MILES_PER_DEGREE
    val length2 = x(to) * x(to) + y(to) * y(to)
    val along = if (length2 == 0.0) 0.0 else ((x(point) * x(to) + y(point) * y(to)) / length2).coerceIn(0.0, 1.0)
    return hypot(x(point) - along * x(to), y(point) - along * y(to))
}
