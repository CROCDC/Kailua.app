package app.kailua.feature.routes

import app.kailua.core.domain.routes.Ahead
import app.kailua.core.domain.routes.Change
import app.kailua.core.domain.routes.ChangeKind
import app.kailua.core.domain.routes.ForecastWind
import app.kailua.core.domain.routes.PointOfSail
import app.kailua.core.domain.routes.RouteCurrent
import app.kailua.core.domain.routes.RouteForecastState
import app.kailua.core.domain.routes.Stream
import app.kailua.core.ui.clockText
import app.kailua.core.ui.duration
import app.kailua.core.ui.knots
import app.kailua.core.ui.side
import app.kailua.core.ui.sideAngle
import kotlin.math.abs
import kotlin.math.roundToInt

internal val PointOfSail.label: String
    get() = when (this) {
        PointOfSail.BEATING -> "bordos"
        PointOfSail.CLOSE -> "ceñida"
        PointOfSail.BEAM -> "través"
        PointOfSail.BROAD -> "largo"
        PointOfSail.RUNNING -> "popa"
    }

/** `A las 13:00`, o `Mañana 04:00`. */
private fun Ahead.whenText(nowMs: Long) = clockText(atMs, nowMs).let { if (it.first().isDigit() && '/' !in it) "A las $it" else it.replaceFirstChar(Char::uppercase) }

internal fun Change.title(nowMs: Long): String = ahead.whenText(nowMs) + " " + when (kind) {
    ChangeKind.STARTS_BEATING -> "se te cierra el viento"
    ChangeKind.STOPS_BEATING -> "se te abre el viento"
    ChangeKind.OTHER_SIDE -> "el viento pasa a ${side(ahead.twaDeg!!).label?.lowercase()}"
    ChangeKind.STRONGER -> "sube a ${ahead.wind!!.knots.roundToInt()} kn"
    ChangeKind.WEAKER -> "baja a ${ahead.wind!!.knots.roundToInt()} kn"
    ChangeKind.CURRENT_WITH -> "la corriente ya va a favor"
    ChangeKind.CURRENT_AGAINST -> "la corriente ya va en contra"
}

internal fun Change.hint(): String = when (kind) {
    ChangeKind.STARTS_BEATING -> "Queda a ${ahead.angle()} de la derrota: hay que hacer bordos."
    ChangeKind.STOPS_BEATING -> "Queda a ${ahead.angle()} de la derrota: ya no hacen falta bordos."
    ChangeKind.OTHER_SIDE -> "Queda a ${ahead.angle()} de la derrota, de ${ahead.pointOfSail!!.label}."
    ChangeKind.STRONGER, ChangeKind.WEAKER -> ahead.wind!!.gustKnots?.let { "Con rachas de ${it.roundToInt()} kn." } ?: "Sin dato de rachas."
    ChangeKind.CURRENT_WITH, ChangeKind.CURRENT_AGAINST ->
        (ahead.current?.knots?.let { "Unos ${knots(abs(it))}. " } ?: "") + "Puede adelantarse o atrasarse una hora y media."
}

private fun Ahead.angle() = sideAngle(twaDeg!!)

internal fun ForecastWind.gustText() = gustKnots?.let { "racha ${it.roundToInt()}" } ?: "sin racha"

/** Los modelos no dicen lo mismo: `8 a 15 kn`. */
internal fun ForecastWind.disputeText() = "${lowestKnots.roundToInt()} a ${highestKnots.roundToInt()} kn, según el modelo"

/** Más viejo que esto, los modelos ya sacaron otro. */
private const val OLD_MS = 6 * 3_600_000L

/** Qué pasa con el pronóstico, si algo pasa. */
internal fun RouteForecastState.problem(nowMs: Long): Pair<String, String>? {
    val ageMs = forecast?.let { nowMs - it.downloadedMs }
    return when {
        ageMs == null -> if (failed) "Sin pronóstico" to "No hay internet. Se baja solo cuando vuelva la señal." else null
        ageMs >= OLD_MS -> "Pronóstico de hace ${duration(ageMs)}" to if (failed) "No hay internet. Se baja solo cuando vuelva la señal." else "Tocá Actualizar."
        else -> null
    }
}

/** Lo que se mide contra lo que se esperaba: dice cuánto creerle al resto. */
internal fun comparison(measuredKnots: Double, forecast: ForecastWind): String {
    val difference = (measuredKnots - forecast.knots).roundToInt()
    return when {
        abs(difference) < 2 -> "Como decía el pronóstico"
        difference > 0 -> "$difference kn más que el pronóstico"
        else -> "${-difference} kn menos que el pronóstico"
    }
}

/** `0,5 kn a favor`. Sin nudos si solo se sabe por la marea. */
internal fun RouteCurrent.text(): String {
    val strength = knots?.let { "${knots(abs(it))} " }.orEmpty()
    return when (stream) {
        Stream.WITH -> "${strength}a favor"
        Stream.AGAINST -> "${strength}en contra"
        Stream.SLACK -> "casi nada"
        Stream.TURNING_WITH -> "cambiando a favor"
        Stream.TURNING_AGAINST -> "cambiando en contra"
    }
}
