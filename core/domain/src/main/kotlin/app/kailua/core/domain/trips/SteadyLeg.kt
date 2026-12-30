package app.kailua.core.domain.trips

import app.kailua.core.domain.normalize180
import app.kailua.core.domain.meanAngle
import kotlin.math.abs
import kotlin.math.sign

/**
 * Un rato navegando parejo: sirve para comparar. Solo de acá sale la polar propia.
 *
 * @property twaDeg de −180 a 180, positivo a estribor.
 */
data class SteadyLeg(
    val fromMs: Long,
    val toMs: Long,
    val sails: Sails,
    val twsKnots: Double,
    val twaDeg: Double,
    val sogKnots: Double,
    val vmgKnots: Double,
) {
    val seconds: Long get() = (toMs - fromMs) / 1000
}

private const val MIN_LEG_MS = 60_000L
private const val SETTLING_MS = 60_000L
private const val MAX_TWA_CHANGE_DEG = 10.0
private const val MAX_SOG_CHANGE_KNOTS = 0.5

/** En la proa y en la popa el ángulo cambia de banda solo, sin que nadie vire. */
private const val CLEAR_TACK_DEG = 15.0

/**
 * Los tramos estables: al menos 60 s a vela, con el TWA variando menos de 10° y el SOG menos de
 * 0,5 kn, y pasados 60 s de cada virada, trasluchada, cambio de velas o apagada del motor.
 */
fun List<TrackPoint>.steadyLegs(): List<SteadyLeg> {
    val legs = mutableListOf<SteadyLeg>()
    var start = 0
    fun close(end: Int) {
        if (end > start && this[end - 1].sample.atMs - this[start].sample.atMs >= MIN_LEG_MS) legs += leg(start, end)
    }
    val settled = settledPoints()
    for (index in indices) {
        if (!settled[index]) {
            close(index)
            start = index + 1
            continue
        }
        if (index > start && !isEven(start, index)) {
            val before = legs.size
            close(index)
            // Un tramo que sirvió no se reparte con el siguiente. Si no llegó, se achica desde el comienzo.
            if (legs.size > before) start = index else while (!isEven(start, index)) start++
        }
    }
    close(size)
    return legs
}

/** Navegando a vela, con todos los datos, y lejos de la última maniobra. */
private fun List<TrackPoint>.settledPoints(): BooleanArray {
    var maneuverMs = firstOrNull()?.sample?.atMs ?: 0
    var tack = 0.0
    var rig: Rig? = null
    return BooleanArray(size) { index ->
        val point = this[index]
        val twa = point.trueWind?.angleDeg
        if (point.rig != rig || point.afterGap) maneuverMs = point.sample.atMs
        rig = point.rig
        if (twa != null && abs(twa) in CLEAR_TACK_DEG..180 - CLEAR_TACK_DEG) {
            if (tack != 0.0 && sign(twa) != tack) maneuverMs = point.sample.atMs
            tack = sign(twa)
        }
        point.rig.isSailing && twa != null && point.sogKnots != null && point.sample.atMs - maneuverMs >= SETTLING_MS
    }
}

private fun List<TrackPoint>.isEven(start: Int, end: Int): Boolean {
    val reference = this[start].twa
    var minAngle = 0.0
    var maxAngle = 0.0
    var minSog = Double.MAX_VALUE
    var maxSog = 0.0
    for (index in start..end) {
        val angle = normalize180(this[index].twa - reference)
        minAngle = minOf(minAngle, angle)
        maxAngle = maxOf(maxAngle, angle)
        minSog = minOf(minSog, this[index].sogKnots!!)
        maxSog = maxOf(maxSog, this[index].sogKnots!!)
    }
    return maxAngle - minAngle < MAX_TWA_CHANGE_DEG && maxSog - minSog < MAX_SOG_CHANGE_KNOTS
}

private val TrackPoint.twa: Double get() = trueWind!!.angleDeg!!

private fun List<TrackPoint>.leg(start: Int, end: Int): SteadyLeg {
    val points = subList(start, end)
    return SteadyLeg(
        fromMs = points.first().sample.atMs,
        toMs = points.last().sample.atMs,
        sails = points.first().rig.sails,
        twsKnots = points.map { it.trueWind!!.speedKnots }.average(),
        twaDeg = normalize180(meanAngle(points.map { it.twa })!!),
        sogKnots = points.map { it.sogKnots!! }.average(),
        vmgKnots = points.map { it.trueWind!!.vmgKnots!! }.average(),
    )
}
