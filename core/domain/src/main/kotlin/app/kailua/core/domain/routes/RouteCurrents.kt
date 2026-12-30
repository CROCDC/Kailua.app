package app.kailua.core.domain.routes

import app.kailua.core.domain.river.RiverReport
import app.kailua.core.domain.river.TideOutlook
import app.kailua.core.domain.river.TideStation
import app.kailua.core.domain.trips.milesBetween
import app.kailua.core.nmea.GeoPoint
import kotlin.math.abs
import kotlin.math.cos

/** @property towardDeg hacia dónde va: al revés que el viento. */
data class CurrentReading(val atMs: Long, val knots: Double, val towardDeg: Double)

/** @property grid de qué punto del modelo sale: el más cercano con agua puede estar lejos. */
data class PlaceCurrent(val position: GeoPoint, val grid: GeoPoint, val hours: List<CurrentReading>) {

    /**
     * Cerca de San Isidro el modelo casi no tiene agua: contesta con un punto a 14 km, o con uno donde nada se mueve. Eso no
     * es que no haya corriente, es que no sabe.
     */
    val isUsable: Boolean get() = milesBetween(position, grid) <= FAR_MILES && hours.any { it.knots >= STILL_KNOTS }

    private companion object {
        /** El modelo tiene un punto cada 8 km. */
        const val FAR_MILES = 4.5
        const val STILL_KNOTS = 0.2
    }
}

enum class Stream {
    WITH,
    AGAINST,

    /** Floja, o de costado. */
    SLACK,

    /** Por esa hora se da vuelta y queda a favor, pero no se puede saber a qué hora justo. */
    TURNING_WITH,
    TURNING_AGAINST,
}

/**
 * La corriente en un lugar y a una hora, respecto de la derrota.
 *
 * @property knots cuánto empuja o frena: positivo a favor. Null si solo se sabe para qué lado va, por la marea.
 */
data class RouteCurrent(val stream: Stream, val knots: Double?)

/**
 * La corriente a lo largo de una derrota. Donde el modelo sirve, la suya. Donde no, o sin haberlo bajado nunca, la marea: en
 * creciente va río arriba y en bajante río abajo, sin decir con qué fuerza. Donde hay modelo para comparar, esa regla coincide
 * con él 98 de cada 100 veces.
 *
 * Ninguna de las dos acierta la hora justa. Contra seis semanas de mareógrafos, el modelo erra hasta hora y media para un lado
 * o para el otro (`tools/corrientes/comparar.py`): si en ese rato cambia de lado, no se elige uno.
 */
class RouteCurrents(private val places: List<PlaceCurrent>, private val report: RiverReport, private val nowMs: Long) {

    private val tides = mutableMapOf<TideStation, Tide>()

    fun at(place: RoutePlace, atMs: Long): RouteCurrent? = fromModel(place, atMs) ?: fromTide(place, atMs)

    private fun fromModel(place: RoutePlace, atMs: Long): RouteCurrent? {
        val near = places.minByOrNull { milesBetween(it.position, place.position) }?.takeIf { it.isUsable } ?: return null
        fun along(ms: Long): Double? = near.hours.minByOrNull { abs(it.atMs - ms) }
            ?.takeIf { abs(it.atMs - ms) <= HOUR_MS / 2 }
            ?.let { it.knots * cos(Math.toRadians(it.towardDeg - place.courseDeg)) }

        val now = along(atMs) ?: return null
        val around = DOUBT_STEPS.mapNotNull { along(atMs + it) }
        val sides = around.filter { abs(it) >= WEAK_KNOTS }.map { it > 0 }
        return RouteCurrent(
            stream = when {
                sides.distinct().size > 1 -> turningTo(sides.last())
                now >= WEAK_KNOTS -> Stream.WITH
                now <= -WEAK_KNOTS -> Stream.AGAINST
                else -> Stream.SLACK
            },
            knots = now,
        )
    }

    private fun fromTide(place: RoutePlace, atMs: Long): RouteCurrent? {
        val station = TideStation.entries.minBy { milesBetween(GeoPoint(it.latitude, it.longitude), place.position) }
        if (milesBetween(GeoPoint(station.latitude, station.longitude), place.position) > STATION_MILES) return null
        val tide = tides.getOrPut(station) { Tide(station) }
        val along = cos(Math.toRadians(station.floodDeg - place.courseDeg))
        if (abs(along) < ACROSS) return RouteCurrent(Stream.SLACK, null)
        val rising = DOUBT_STEPS.mapNotNull { tide.rises(atMs + it - station.turnDelayMs) }
        return when {
            rising.isEmpty() -> null
            rising.distinct().size > 1 -> RouteCurrent(turningTo(rising.last() == along > 0), null)
            rising.first() == along > 0 -> RouteCurrent(Stream.WITH, null)
            else -> RouteCurrent(Stream.AGAINST, null)
        }
    }

    /** La corriente de ahora depende de lo que hizo el agua hace un rato, así que también hace falta lo que ya pasó. */
    private inner class Tide(station: TideStation) {
        private val before = TideOutlook.of(station, report, nowMs - PAST_MS)
        private val after = TideOutlook.of(station, report, nowMs)

        /** Null más allá de lo que se calcula. */
        fun rises(ms: Long): Boolean? {
            val tide = if (ms < nowMs) before else after
            val index = ((ms - tide.nowMs) / TideOutlook.STEP_MS).toInt()
            return tide.curve.getOrNull(index + 1)?.let { it.meters > tide.curve[index].meters }
        }
    }

    private fun turningTo(with: Boolean) = if (with) Stream.TURNING_WITH else Stream.TURNING_AGAINST

    private companion object {
        const val HOUR_MS = 3_600_000L
        const val PAST_MS = 4 * HOUR_MS
        val DOUBT_STEPS = listOf(-90, -60, -30, 0, 30, 60, 90).map { it * 60_000L }

        /** Menos que esto no se nota en la llegada, y está por debajo de lo que el modelo sabe. */
        const val WEAK_KNOTS = 0.15
        const val STATION_MILES = 12.0

        /** Con el eje de la corriente a más de 70° del rumbo, ni empuja ni frena. */
        const val ACROSS = 0.34
    }
}

/** Hacia dónde va la corriente en creciente: el eje en que se mueve en el modelo cerca de cada mareógrafo. En San Fernando, el de la costa. */
private val TideStation.floodDeg: Double
    get() = when (this) {
        TideStation.SAN_FERNANDO -> 329.0
        TideStation.BUENOS_AIRES -> 325.0
        TideStation.NORDEN -> 300.0
        TideStation.COLONIA -> 293.0
    }

/** Cuánto después de que el agua empieza a subir la corriente se da vuelta. En San Fernando, como en Buenos Aires. */
private val TideStation.turnDelayMs: Long
    get() = when (this) {
        TideStation.SAN_FERNANDO, TideStation.BUENOS_AIRES -> 90 * 60_000L
        TideStation.NORDEN -> 100 * 60_000L
        TideStation.COLONIA -> 50 * 60_000L
    }
