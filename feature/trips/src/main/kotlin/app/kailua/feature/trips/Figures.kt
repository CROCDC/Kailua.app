package app.kailua.feature.trips

import app.kailua.core.domain.trips.TripAnalysis
import app.kailua.core.domain.trips.TripSummary
import app.kailua.core.ui.NO_DATA
import app.kailua.core.ui.decimal
import app.kailua.core.ui.knots
import app.kailua.core.ui.shortDuration

/** Los números de la salida, para la pantalla y para el PDF. */
internal data class TripFigure(val label: String, val value: String, val unit: String? = null)

internal fun TripAnalysis.figures(): List<TripFigure> = listOfNotNull(
    TripFigure("Distancia", decimal(summary.miles), "mn"),
    TripFigure("Duración", shortDuration(durationMs)),
    TripFigure("A vela", shortDuration(summary.sailingMs)),
    TripFigure("A motor", shortDuration(summary.engineMs - outboardMs - sailingWithOutboardMs)),
    TripFigure("Fuera de borda", shortDuration(outboardMs)).takeIf { outboardMs > 0 },
    TripFigure("Vela + fuera de borda", shortDuration(sailingWithOutboardMs)).takeIf { sailingWithOutboardMs > 0 },
    TripFigure("Velocidad media", summary.averageSogKnots?.let(::decimal) ?: NO_DATA, "kn"),
    TripFigure("Máxima en 10 s", summary.maxSogKnots?.let(::decimal) ?: NO_DATA, "kn"),
    TripFigure("Sin datos", shortDuration(summary.gapMs)).takeIf { summary.gapMs > 0 },
)

/** Viento real estimado: `6,2 a 12,8 kn`. */
internal fun TripSummary.windText(): String {
    val (min, max) = minTwsKnots to maxTwsKnots
    return if (min != null && max != null) "${decimal(min)} a ${knots(max)}" else NO_DATA
}
