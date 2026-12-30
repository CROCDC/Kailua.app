package app.kailua.core.domain

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Viento real estimado: toma el SOG como velocidad del barco y el COG como rumbo de proa,
 * porque no hay corredera ni compás. La corriente y el abatimiento lo contaminan.
 *
 * @property angleDeg de −180 a 180, positivo a estribor. Null en calma: no hay de dónde.
 * @property directionDeg de dónde viene, geográfica. Null si el COG no sirve.
 * @property vmgKnots positivo ciñendo, negativo en popa.
 */
data class TrueWind(
    val speedKnots: Double,
    val angleDeg: Double?,
    val directionDeg: Double?,
    val vmgKnots: Double?,
)

/** Con menos que esto el COG es ruido. */
const val MIN_SOG_FOR_COG_KNOTS = 1.5

private const val CALM_KNOTS = 0.1

fun trueWind(awaDeg: Double, awsKnots: Double, sogKnots: Double, cogDeg: Double?): TrueWind {
    val awa = Math.toRadians(awaDeg)
    val x = awsKnots * cos(awa) - sogKnots
    val y = awsKnots * sin(awa)
    val speed = hypot(x, y)
    if (speed < CALM_KNOTS) return TrueWind(speed, null, null, null)

    val angle = Math.toDegrees(atan2(y, x))
    return TrueWind(
        speedKnots = speed,
        angleDeg = angle,
        directionDeg = cogDeg?.takeIf { sogKnots >= MIN_SOG_FOR_COG_KNOTS }?.let { normalize360(it + angle) },
        vmgKnots = sogKnots * cos(Math.toRadians(angle)),
    )
}

/** El de varios segundos juntos: con una sola muestra, cada ola lo haría saltar. */
fun averageTrueWind(
    awaDeg: List<Double>,
    awsKnots: List<Double>,
    sogKnots: List<Double>,
    cogDeg: List<Double>,
    alignmentDeg: Double,
): TrueWind = trueWind(
    // Sin ángulo solo si no hay viento aparente, y entonces el ángulo no pesa en la cuenta.
    awaDeg = normalize180((meanAngle(awaDeg) ?: 0.0) + alignmentDeg),
    awsKnots = awsKnots.average(),
    sogKnots = sogKnots.average(),
    cogDeg = meanAngle(cogDeg),
)
