package app.kailua.core.domain.trips

import app.kailua.core.domain.DataSource
import app.kailua.core.nmea.GeoPoint

/**
 * Una salida. Las horas son del equipo, en milisegundos desde 1970.
 *
 * @property endedMs null mientras está en curso.
 * @property source lo que no sea [DataSource.LIVE] nunca alimenta la polar.
 */
data class Trip(val id: Long, val startedMs: Long, val endedMs: Long?, val source: DataSource)

/**
 * Lo que midieron los equipos en un segundo. Null es que en ese segundo no era válido.
 *
 * @property awaDeg como lo mandó el anemómetro, de −180 a 180. La alineación se aplica al analizar:
 *   así corregirla arregla también las salidas viejas.
 * @property aisHeard los barcos escuchados en los últimos 10 minutos. Null si el AIS no mandó nada.
 * @property aisSent dónde dijo el AIS que estabas, si en ese segundo salió por radio.
 */
data class Sample(
    val atMs: Long,
    val position: GeoPoint? = null,
    val sogKnots: Double? = null,
    val cogDeg: Double? = null,
    val awaDeg: Double? = null,
    val awsKnots: Double? = null,
    val aisHeard: Int? = null,
    val aisSent: GeoPoint? = null,
)

enum class Mainsail(val label: String) {
    DOWN("Sin mayor"), FULL("Mayor"), REEF_1("1 rizo"), REEF_2("2 rizos")
}

/** @property headsail el nombre que le puso el usuario, o null si no hay ninguna. */
data class Sails(val mainsail: Mainsail = Mainsail.DOWN, val headsail: String? = null) {
    val isUp: Boolean get() = mainsail != Mainsail.DOWN || headsail != null

    val label: String get() = when {
        !isUp -> "Sin velas"
        mainsail == Mainsail.DOWN -> headsail!!
        else -> listOfNotNull(mainsail.label, headsail).joinToString(" y ")
    }
}

/** Lo que marca el usuario con un toque. */
sealed interface TripEvent {
    val atMs: Long

    data class SailsChanged(override val atMs: Long, val sails: Sails) : TripEvent
    data class EngineChanged(override val atMs: Long, val on: Boolean) : TripEvent
    data class Note(override val atMs: Long, val text: String) : TripEvent
}

/** El aparejo en un momento. Se sale de la amarra a motor y sin velas. */
data class Rig(val sails: Sails = Sails(), val engineOn: Boolean = true) {
    val isSailing: Boolean get() = !engineOn && sails.isUp

    operator fun plus(event: TripEvent): Rig = when (event) {
        is TripEvent.SailsChanged -> copy(sails = event.sails)
        is TripEvent.EngineChanged -> copy(engineOn = event.on)
        is TripEvent.Note -> this
    }
}

val List<TripEvent>.rig: Rig get() = fold(Rig()) { rig, event -> rig + event }
