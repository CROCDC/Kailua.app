package app.kailua.core.domain

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** De 0 (incluido) a 360: rumbos y direcciones. */
fun normalize360(degrees: Double): Double = ((degrees % 360) + 360) % 360

/** De −180 a 180, positivo a estribor: ángulos respecto de la proa. */
fun normalize180(degrees: Double): Double = normalize360(degrees).let { if (it > 180) it - 360 else it }

/** Separación entre dos ángulos por el camino corto, de 0 a 180. */
fun angleBetween(a: Double, b: Double): Double = abs(normalize180(a - b))

/**
 * Promedio vectorial, de 0 a 360: el de 350° y 10° es 0°, no 180°.
 * Null si no hay ángulos o si se anulan entre sí.
 */
fun meanAngle(degrees: Iterable<Double>): Double? {
    var x = 0.0
    var y = 0.0
    var count = 0
    for (angle in degrees) {
        x += cos(Math.toRadians(angle))
        y += sin(Math.toRadians(angle))
        count++
    }
    if (count == 0 || hypot(x, y) / count < 1e-6) return null
    return normalize360(Math.toDegrees(atan2(y, x)))
}
