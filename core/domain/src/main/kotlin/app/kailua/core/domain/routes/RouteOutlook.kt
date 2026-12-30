package app.kailua.core.domain.routes

import app.kailua.core.domain.normalize180
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sign

/** Cómo entra el viento respecto de la derrota. */
enum class PointOfSail(val upToDeg: Double) {
    /** Más cerrado de lo que ciñe el barco: hay que hacer bordos. */
    BEATING(45.0),
    CLOSE(70.0),
    BEAM(110.0),
    BROAD(150.0),
    RUNNING(180.0);

    companion object {
        fun of(twaDeg: Double) = entries.first { abs(twaDeg) <= it.upToDeg }
    }
}

/**
 * Dónde se va a estar y qué viento hay ahí a esa hora.
 *
 * @property twaDeg el ángulo del viento con la derrota, de −180 a 180, positivo a estribor. Null si es variable.
 * @property current null si no se sabe.
 * @property isArrival la última: la llegada.
 */
data class Ahead(
    val atMs: Long,
    val place: RoutePlace,
    val wind: ForecastWind?,
    val twaDeg: Double?,
    val current: RouteCurrent? = null,
    val isArrival: Boolean = false,
) {
    val pointOfSail: PointOfSail? get() = twaDeg?.let(PointOfSail::of)
}

enum class ChangeKind { STARTS_BEATING, STOPS_BEATING, OTHER_SIDE, STRONGER, WEAKER, CURRENT_WITH, CURRENT_AGAINST }

/** Algo que va a cambiar. @property ahead la primera hora en que ya cambió. */
data class Change(val kind: ChangeKind, val ahead: Ahead)

/** De dónde sale la velocidad con que se calcula a qué hora se pasa por cada lugar. */
enum class SpeedBasis {
    /** Lo que se avanzó en la derrota en la última media hora. */
    MADE_GOOD,

    /** La que puso el usuario. */
    BY_HAND,
}

/**
 * Lo que viene en una derrota.
 *
 * @property ahead ahora, cada hora en punto, y la llegada.
 * @property changes los primeros de cada tipo, en orden.
 * @property arrivalMs null si a esa velocidad no se llega en [MAX_HOURS].
 */
data class RouteOutlook(val ahead: List<Ahead>, val changes: List<Change>, val arrivalMs: Long?) {
    companion object {
        const val MAX_HOURS = 24

        /**
         * @param doneMiles lo que ya se hizo de la derrota.
         * @param knots con [SpeedBasis.BY_HAND], la del barco en el agua: si hay que hacer bordos, hacia el destino se avanza
         *   menos, y la corriente suma o resta. Lo avanzado de verdad ya tiene las dos cosas adentro.
         */
        fun of(route: Route, doneMiles: Double, startMs: Long, knots: Double, basis: SpeedBasis, forecast: RouteForecast?, currents: RouteCurrents? = null): RouteOutlook {
            fun ahead(atMs: Long, miles: Double, isArrival: Boolean = false): Ahead {
                val place = route.place(miles)
                val wind = forecast?.at(place.position, atMs)
                return Ahead(atMs, place, wind, wind?.fromDeg?.let { normalize180(it - place.courseDeg) }, currents?.at(place, atMs), isArrival)
            }

            val total = route.miles
            val rows = mutableListOf(ahead(startMs, doneMiles))
            var miles = doneMiles
            var atMs = startMs
            while (miles < total && atMs - startMs < MAX_HOURS * HOUR_MS) {
                val advance = when (basis) {
                    SpeedBasis.MADE_GOOD -> knots
                    SpeedBasis.BY_HAND -> ahead(atMs, miles).let { knots * beatingFactor(it.twaDeg) + (it.current?.knots ?: 0.0) }.coerceAtLeast(MIN_KNOTS)
                }
                val next = (atMs / STEP_MS + 1) * STEP_MS
                miles += advance * (next - atMs) / HOUR_MS
                if (miles >= total) {
                    atMs = next - ((miles - total) / advance * HOUR_MS).toLong()
                } else {
                    atMs = next
                    if (next % HOUR_MS == 0L) rows += ahead(next, miles)
                }
            }
            val arrivalMs = atMs.takeIf { miles >= total }
            if (arrivalMs != null) rows += ahead(arrivalMs, total, isArrival = true)
            return RouteOutlook(rows, rows.changes(), arrivalMs)
        }

        /**
         * Con bordos a 45° de cada lado, lo que se avanza hacia el destino por cada milla navegada. Son los 45° de un
         * crucero cualquiera hasta que haya una polar propia.
         */
        private fun beatingFactor(twaDeg: Double?): Double {
            if (twaDeg == null || PointOfSail.of(twaDeg) != PointOfSail.BEATING) return 1.0
            return cos(Math.toRadians(PointOfSail.BEATING.upToDeg)) / cos(Math.toRadians(twaDeg))
        }

        /** Con menos no se llega nunca, y la cuenta no dice nada. */
        private const val MIN_KNOTS = 0.5
        private const val HOUR_MS = 3_600_000L
        private const val STEP_MS = HOUR_MS / 12
    }
}

private const val CHANGE_KNOTS = 5.0

/** En la proa y en la popa el viento cambia de banda por nada. */
private const val CLEAR_SIDE_DEG = 20.0

/** Compara cada hora con la anterior, y la fuerza con la de ahora: subir de a poco también es subir. */
private fun List<Ahead>.changes(): List<Change> {
    val found = mutableListOf<Change>()
    fun add(kind: ChangeKind, ahead: Ahead) {
        if (found.none { it.kind == kind }) found += Change(kind, ahead)
    }
    val now = firstOrNull()?.wind
    // Mientras se da vuelta no se dice nada: se avisa cuando ya está del otro lado.
    var stream: Stream? = null
    for (it in this) {
        val next = it.current?.stream?.takeIf { it == Stream.WITH || it == Stream.AGAINST } ?: continue
        if (stream != null && next != stream) add(if (next == Stream.WITH) ChangeKind.CURRENT_WITH else ChangeKind.CURRENT_AGAINST, it)
        stream = next
    }
    zipWithNext { before, after ->
        val (from, to) = before.twaDeg to after.twaDeg
        if (from != null && to != null) {
            val (was, willBe) = before.pointOfSail to after.pointOfSail
            if (was != PointOfSail.BEATING && willBe == PointOfSail.BEATING) add(ChangeKind.STARTS_BEATING, after)
            if (was == PointOfSail.BEATING && willBe != PointOfSail.BEATING) add(ChangeKind.STOPS_BEATING, after)
            val clear = CLEAR_SIDE_DEG..180 - CLEAR_SIDE_DEG
            if (sign(from) != sign(to) && abs(from) in clear && abs(to) in clear) add(ChangeKind.OTHER_SIDE, after)
        }
        val wind = after.wind
        if (now != null && wind != null) {
            if (wind.knots - now.knots >= CHANGE_KNOTS) add(ChangeKind.STRONGER, after)
            if (now.knots - wind.knots >= CHANGE_KNOTS) add(ChangeKind.WEAKER, after)
        }
    }
    return found.sortedBy { it.ahead.atMs }
}
