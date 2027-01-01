package app.kailua.core.domain.river

import kotlin.math.cos
import kotlin.math.sin

internal data class Wave(val cos: Double, val sin: Double)

/** La marea que hacen la luna y el sol en un lugar: se sabe para cualquier fecha, sin internet. Lo que no sabe es el viento. */
internal class Harmonics(private val mean: Double, private val waves: Map<String, Wave>) {

    fun at(ms: Long): Double {
        val hours = (ms - EPOCH_MS) / HOUR_MS.toDouble()
        val node = Math.toRadians(125.0445 - 0.0529539 * (ms - J2000_MS) / (24.0 * HOUR_MS))
        return mean + waves.entries.sumOf { (name, wave) ->
            val nodal = nodal(name, node)
            val angle = Math.toRadians(TideConstants.SPEEDS.getValue(name) * hours + nodal.shiftDeg)
            nodal.factor * (wave.cos * cos(angle) + wave.sin * sin(angle))
        }
    }

    private class Nodal(val factor: Double, val shiftDeg: Double)

    /** La órbita de la luna se inclina en un ciclo de 18,6 años, y eso agranda y corre sus ondas. */
    private fun nodal(name: String, node: Double): Nodal = when (name) {
        "M2", "N2", "NU2", "MU2", "2N2", "L2", "MS4" -> Nodal(1 - 0.037 * cos(node), -2.1 * sin(node))
        "M4", "MN4" -> Nodal((1 - 0.037 * cos(node)).let { it * it }, -4.2 * sin(node))
        "O1", "Q1" -> Nodal(1.009 + 0.187 * cos(node), 10.8 * sin(node))
        "K1" -> Nodal(1.006 + 0.115 * cos(node), -8.9 * sin(node))
        "K2" -> Nodal(1.024 + 0.286 * cos(node), -17.7 * sin(node))
        else -> Nodal(1.0, 0.0)
    }

    private companion object {
        const val EPOCH_MS = 1_577_836_800_000L // 1/1/2020, 0 UTC
        const val J2000_MS = 946_728_000_000L
    }
}
