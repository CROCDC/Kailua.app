package app.kailua.feature.river

import app.kailua.core.domain.river.TideBasis
import app.kailua.core.domain.river.TideOutlook
import app.kailua.core.domain.river.TideTrend
import app.kailua.core.domain.river.TideTurn
import app.kailua.core.domain.river.WindReading
import app.kailua.core.ui.bearing
import app.kailua.core.ui.decimal
import app.kailua.core.ui.duration
import app.kailua.core.ui.meters
import kotlin.math.abs
import kotlin.math.roundToInt

internal val TideTrend.label: String
    get() = when (this) {
        TideTrend.RISING -> "Subiendo"
        TideTrend.FALLING -> "Bajando"
        TideTrend.STEADY -> "Estable"
    }

internal fun TideOutlook.rateText(): String = "${meters(abs(ratePerHour))} por hora"

/** Lo que falta para la primera, y después lo que va de una a la otra: `Sube 1,2 m en 8 h 40 min`. */
internal fun TideOutlook.changeText(turn: TideTurn): String {
    val previous = turns.getOrNull(turns.indexOf(turn) - 1)
    val change = turn.meters - (previous?.meters ?: nowMeters)
    return "${if (change >= 0) "Sube" else "Baja"} ${decimal(abs(change))} m en ${duration(turn.atMs - (previous?.atMs ?: nowMs))}"
}

internal fun TideOutlook.basisText(): String = when (basis) {
    TideBasis.FORECAST -> "Con el pronóstico del INA, que cuenta el viento que viene, y lo último medido."
    TideBasis.MEASURED -> "Con la luna y lo último medido. No sabe del viento que viene."
    TideBasis.MOON_ONLY -> "Solo la luna: el viento la puede cambiar más de medio metro. Con internet se corrige con lo medido."
}

/** `14 kn, racha 31`. */
internal fun WindReading.strengthText(): String =
    "${knots.roundToInt()} kn" + (gustKnots?.let { ", racha ${it.roundToInt()}" } ?: "")

private val POINTS = listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")

/** De dónde viene: `SE 140°`. */
internal fun WindReading.fromText(): String = when (val from = fromDeg) {
    null -> if (knots < 1) "calma" else "variable"
    else -> "${POINTS[(from / 45).roundToInt() % 8]} ${bearing(from)}"
}
