package app.kailua.core.domain.routes

import app.kailua.core.domain.normalize360
import app.kailua.core.domain.trips.milesBetween
import app.kailua.core.nmea.GeoPoint
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos

/** @property courseDeg el rumbo del tramo, sobre el fondo. */
data class RoutePlace(val position: GeoPoint, val courseDeg: Double)

private class Leg(val from: GeoPoint, val to: GeoPoint, val startMiles: Double) {
    val miles = milesBetween(from, to)

    fun position(miles: Double): GeoPoint {
        val part = if (this.miles == 0.0) 0.0 else (miles / this.miles).coerceIn(0.0, 1.0)
        return GeoPoint(from.latitude + (to.latitude - from.latitude) * part, from.longitude + (to.longitude - from.longitude) * part)
    }

    val courseDeg: Double get() {
        val shrink = cos(Math.toRadians((from.latitude + to.latitude) / 2))
        return normalize360(Math.toDegrees(atan2((to.longitude - from.longitude) * shrink, to.latitude - from.latitude)))
    }

    /** Lo más cerca que pasa de [point], contado desde el comienzo de la derrota. */
    fun nearest(point: GeoPoint): Double {
        val shrink = cos(Math.toRadians(from.latitude))
        val (dx, dy) = (to.longitude - from.longitude) * shrink to to.latitude - from.latitude
        val (px, py) = (point.longitude - from.longitude) * shrink to point.latitude - from.latitude
        val length2 = dx * dx + dy * dy
        return startMiles + if (length2 == 0.0) 0.0 else miles * ((px * dx + py * dy) / length2).coerceIn(0.0, 1.0)
    }
}

private fun Route.legs(): List<Leg> {
    var miles = 0.0
    return points.zipWithNext { from, to -> Leg(from.position, to.position, miles).also { miles += it.miles } }
}

/** @param miles desde el comienzo. Pasada la llegada, la llegada. */
fun Route.place(miles: Double): RoutePlace {
    val legs = legs()
    val leg = legs.lastOrNull { it.startMiles <= miles && it.miles > 0 } ?: legs.first()
    return RoutePlace(leg.position(miles - leg.startMiles), leg.courseDeg)
}

/**
 * Cuánto de la derrota se lleva hecho estando en [position].
 *
 * Una que va y vuelve pasa dos veces por el mismo lugar, así que se busca cerca de lo último que se sabía. Solo si el
 * barco está claramente en otra parte de la derrota, porque arrancó por la mitad o salteó un punto, se salta hasta ahí.
 */
fun Route.advance(doneMiles: Double, position: GeoPoint): Double {
    fun away(miles: Double) = milesBetween(place(miles).position, position)
    val candidates = legs().map { it.nearest(position) }
    val window = doneMiles - BACK_MILES..doneMiles + AHEAD_MILES
    // Donde da la vuelta, a la ida y a la vuelta está igual de cerca: se sigue para adelante, salvo que sea apenas el
    // temblor del GPS, que no puede hacerlo saltar a la vuelta antes de llegar.
    fun cost(miles: Double) = away(miles) + if (miles < doneMiles) (doneMiles - miles) * BACK_COST else (miles - doneMiles) * AHEAD_COST
    // Lo último que se sabía cuenta: puede no haber ninguno cerca.
    val near = (candidates.filter { it in window } + doneMiles).minBy(::cost)
    val far = candidates.filter { it > window.start }.minByOrNull { away(it) + abs(it - doneMiles) * TIE_BREAK } ?: return near
    return if (away(near) - away(far) > JUMP_MILES) far else near
}

private const val BACK_MILES = 1.0
private const val AHEAD_MILES = 2.0
private const val JUMP_MILES = 1.0
private const val BACK_COST = 0.5
private const val AHEAD_COST = 0.05

/** Entre la ida y la vuelta, que pasan por el mismo lugar, la que viene primero. */
private const val TIE_BREAK = 1e-4
