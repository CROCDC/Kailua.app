package app.kailua.core.domain.trips

import app.kailua.core.domain.TrueWind
import app.kailua.core.nmea.GeoPoint
import kotlin.math.abs

/** Lo que la app sugiere. Nunca lo hace sola: decide el usuario, con un toque. */
enum class TripAdvice(val question: String, val accept: String) {
    START("Parece que saliste. ¿Empezamos la salida?", "Empezar"),
    FINISH("Volviste a donde empezó la salida. ¿La terminamos?", "Terminar"),
    ENGINE("Parece que vas a motor. ¿Es así?", "Sí, a motor"),
}

/** Lo que se ve ahora, para aconsejar. */
data class Situation(
    val atMs: Long,
    val position: GeoPoint?,
    val sogKnots: Double?,
    val trueWind: TrueWind?,
    val trip: CurrentTrip?,
)

/**
 * Aconseja cuando algo se sostiene un rato. Inmutable: cada situación da el que sigue.
 *
 * Volver a la amarra es volver a donde empezó la salida: no hace falta cargar nada.
 */
data class TripAdvisor(
    private val movingSinceMs: Long? = null,
    private val moored: Since? = null,
    private val engineSinceMs: Long? = null,
    private val leftMooring: Boolean = false,
    private val rejected: Set<TripAdvice> = emptySet(),
    val advice: TripAdvice? = null,
) {
    data class Since(val tripId: Long, val atMs: Long)

    fun next(now: Situation): TripAdvisor {
        val sog = now.sogKnots
        val moving = if (sog != null && sog >= MOVING_KNOTS) movingSinceMs ?: now.atMs else null
        val trip = now.trip
        val fromStart = trip?.start?.let { start -> now.position?.let { milesBetween(it, start) } }
        val left = trip != null && (leftMooring || (fromStart != null && fromStart > AWAY_MILES))
        val atRest = trip != null && left && fromStart != null && fromStart <= MOORED_MILES && sog != null && sog < STILL_KNOTS
        val rest = if (atRest) moored?.takeIf { it.tripId == trip.trip.id } ?: Since(trip.trip.id, now.atMs) else null
        val engine = if (trip != null && looksLikeEngine(trip.rig, sog, now.trueWind)) engineSinceMs ?: now.atMs else null

        fun lasted(sinceMs: Long?, forMs: Long) = sinceMs != null && now.atMs - sinceMs >= forMs
        val wanted = when {
            trip == null && lasted(moving, START_MS) -> TripAdvice.START
            lasted(rest?.atMs, FINISH_MS) -> TripAdvice.FINISH
            lasted(engine, ENGINE_MS) -> TripAdvice.ENGINE
            else -> null
        }
        // Un «no» vale mientras dure lo que lo motivó.
        val stillRejected = rejected.filterTo(mutableSetOf()) {
            when (it) {
                TripAdvice.START -> trip == null && moving != null
                TripAdvice.FINISH -> rest != null
                TripAdvice.ENGINE -> engine != null
            }
        }
        return TripAdvisor(moving, rest, engine, left, stillRejected, wanted?.takeUnless { it in stillRejected })
    }

    fun reject(): TripAdvisor = copy(rejected = rejected + listOfNotNull(advice), advice = null)

    /** Marcado a vela, y andando de un modo que a vela no se puede. */
    private fun looksLikeEngine(rig: Rig, sog: Double?, wind: TrueWind?): Boolean {
        if (rig.engineOn || sog == null || sog < MOVING_KNOTS) return false
        if (!rig.sails.isUp) return true
        val angle = wind?.angleDeg
        return wind != null && (wind.speedKnots < NO_WIND_KNOTS || (angle != null && abs(angle) < TOO_CLOSE_DEG))
    }

    private companion object {
        const val MOVING_KNOTS = 2.0
        const val STILL_KNOTS = 0.5
        const val START_MS = 60_000L
        const val FINISH_MS = 3 * 60_000L
        const val ENGINE_MS = 60_000L
        const val AWAY_MILES = 0.3
        const val MOORED_MILES = 0.1
        const val NO_WIND_KNOTS = 2.0

        /** Ningún velero ciñe tanto. */
        const val TOO_CLOSE_DEG = 25.0
    }
}
