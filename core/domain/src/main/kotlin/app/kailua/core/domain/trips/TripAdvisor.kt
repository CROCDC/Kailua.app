package app.kailua.core.domain.trips

import app.kailua.core.domain.TrueWind
import app.kailua.core.nmea.GeoPoint
import kotlin.math.abs

/**
 * Lo que la app sugiere o avisa. Se contesta con un toque.
 *
 * @property other la otra forma de decir que sí, si hay dos.
 */
enum class TripAdvice(val question: String, val accept: String, val reject: String = "No", val other: String? = null) {
    STARTED("La salida empezó sola.", "Bien", "Descartarla"),
    FINISH("Volviste a donde empezó la salida. ¿La terminamos?", "Terminar"),
    ENGINE("¿Vas con motor?", "El interno", other = "Fuera de borda"),
}

/** Lo que la app hace sola, sin preguntar. */
sealed interface TripAction {
    /** @property sinceMs cuando se soltó la amarra. */
    data class Start(val sinceMs: Long, val because: Departure) : TripAction
    data object Finish : TripAction
}

/** En qué se notó que salió. */
enum class Departure(val label: String) {
    BERTH("Dejó la amarra"),
    CHART("Una ruta activa o un trazado en Navionics"),
    UNDER_WAY("En marcha desde un lugar que no conoce"),
}

/**
 * Lo que se ve ahora, para aconsejar.
 *
 * @property berths las amarras conocidas: ver [berths].
 * @property charting con una ruta activa o un trazado en curso en Navionics: ver [ChartWatch].
 * @property chartClear se la vio sin ninguno. Un rato sin verla no dice nada: ahí los dos son falsos.
 * @property live con los datos del barco. Una navegación inventada no empieza salidas.
 */
data class Situation(
    val atMs: Long,
    val position: GeoPoint?,
    val sogKnots: Double?,
    val trueWind: TrueWind?,
    val trip: CurrentTrip?,
    val berths: List<GeoPoint> = emptyList(),
    val charting: Boolean = false,
    val chartClear: Boolean = !charting,
    val live: Boolean = true,
)

/** La última vez que el barco estuvo quieto. */
data class Rest(val atMs: Long, val position: GeoPoint) {
    /** Un poco antes: así la salida guarda al barco quieto, y de ahí se aprende la amarra. */
    internal val departureMs: Long get() = atMs - BEFORE_MS

    private companion object {
        const val BEFORE_MS = 30_000L
    }
}

/**
 * Aconseja cuando algo se sostiene un rato. Inmutable: cada situación da el que sigue.
 *
 * La salida empieza sola, sin preguntar, con lo primero de esto que pase:
 * - Al activar una ruta o empezar un trazado en Navionics, aunque el barco esté quieto o sin conexión.
 * - De una amarra conocida, al alejarse: moverse adentro de la dársena no alcanza, y estar cerca
 *   del río tampoco dice nada, porque en el medio puede haber tierra.
 * - De un lugar que no conoce, al minuto de andar.
 *
 * Terminada o descartada una, lo que sigue andando no es otra: hace falta que antes se quede quieto
 * un rato, o que se vaya de la amarra. Un trazado que quedó prendido tampoco es otra: hace falta que
 * se apague y se vuelva a prender, o que después de quedarse quieto se ponga en marcha.
 *
 * Volver a la amarra es volver a donde empezó la salida: no hace falta cargar nada.
 *
 * @property action lo que hay que hacer ahora. Se repite hasta que la salida empiece o termine.
 */
data class TripAdvisor(
    private val movingSinceMs: Long? = null,
    private val lastRest: Rest? = null,
    private val berth: Rest? = null,
    private val moored: Since? = null,
    private val engineSinceMs: Long? = null,
    private val leftMooring: Boolean = false,
    private val startedAloneMs: Long? = null,
    private val stillSinceMs: Long? = null,
    private val sameOuting: Boolean = false,
    private val chartClearSinceMs: Long? = null,
    private val sameChart: Boolean = false,
    private val rejected: Set<TripAdvice> = emptySet(),
    val advice: TripAdvice? = null,
    val action: TripAction? = null,
) {
    data class Since(val tripId: Long, val atMs: Long)

    fun next(now: Situation): TripAdvisor {
        val sog = now.sogKnots
        val moving = if (sog != null && sog >= MOVING_KNOTS) movingSinceMs ?: now.atMs else null
        val resting = if (sog != null && sog < RESTING_KNOTS) now.position?.let { Rest(now.atMs, it) } else null
        val trip = now.trip
        val fromStart = trip?.start?.let { start -> now.position?.let { milesBetween(it, start) } }
        val left = trip != null && (leftMooring || (fromStart != null && fromStart > AWAY_MILES))
        val atRest = trip != null && left && resting != null && fromStart != null && fromStart <= MOORED_MILES
        val rest = if (atRest) moored?.takeIf { it.tripId == trip.trip.id } ?: Since(trip.trip.id, now.atMs) else null
        val engine = if (trip != null && looksLikeEngine(trip.rig, sog, now.trueWind)) engineSinceMs ?: now.atMs else null

        fun lasted(sinceMs: Long?, forMs: Long) = sinceMs != null && now.atMs - sinceMs >= forMs
        val knownBerth = when {
            trip != null -> null
            resting != null && now.berths.any { milesBetween(it, resting.position) <= MOORED_MILES } -> resting
            else -> berth?.takeUnless { lasted(it.atMs, LEAVING_MS) }
        }
        val hasLeftBerth = knownBerth != null && lasted(moving, START_MS) &&
            now.position != null && milesBetween(now.position, knownBerth.position) > OUTSIDE_MILES
        val still = if (resting != null) stillSinceMs ?: now.atMs else null
        val same = trip != null || (sameOuting && !lasted(still, SETTLED_MS))
        val clear = if (now.chartClear) chartClearSinceMs ?: now.atMs else null
        val sameTrack = trip != null || (sameChart && !lasted(clear, CHART_CLEAR_MS))
        val departure = when {
            trip != null || !now.live -> null
            now.charting && !sameTrack -> Departure.CHART
            hasLeftBerth -> Departure.BERTH
            same -> null
            now.charting && lasted(moving, CHARTING_MS) -> Departure.CHART
            knownBerth == null && lasted(moving, START_MS) -> Departure.UNDER_WAY
            else -> null
        }

        // Un «no» vale mientras dure lo que lo motivó.
        val stillRejected = rejected.filterTo(mutableSetOf()) {
            when (it) {
                TripAdvice.STARTED -> trip != null
                TripAdvice.FINISH -> rest != null
                TripAdvice.ENGINE -> engine != null
            }
        }
        val action = when {
            departure != null ->
                TripAction.Start(knownBerth?.departureMs ?: moving?.let(::departedMs) ?: now.atMs, departure)
            lasted(rest?.atMs, FINISH_ALONE_MS) && TripAdvice.FINISH !in stillRejected -> TripAction.Finish
            else -> null
        }
        val alone = if (action is TripAction.Start) {
            now.atMs
        } else {
            // La salida aparece un instante después de pedirla. Sin ella, no hay de qué avisar.
            startedAloneMs?.takeUnless { lasted(it, if (trip == null) APPEARS_MS else NOTICE_MS) }
        }
        val wanted = when {
            lasted(rest?.atMs, FINISH_MS) -> TripAdvice.FINISH
            lasted(engine, ENGINE_MS) -> TripAdvice.ENGINE
            trip != null && alone != null -> TripAdvice.STARTED
            else -> null
        }
        return TripAdvisor(
            movingSinceMs = moving,
            lastRest = resting ?: lastRest,
            berth = knownBerth,
            moored = rest,
            engineSinceMs = engine,
            leftMooring = left,
            startedAloneMs = alone,
            stillSinceMs = still,
            sameOuting = same,
            chartClearSinceMs = clear,
            sameChart = sameTrack,
            rejected = stillRejected,
            advice = wanted?.takeUnless { it in stillRejected },
            action = action,
        )
    }

    /** De nuevo, sin lo que se sabía del barco. El trazado que ya tuvo su salida sigue siendo el mismo. */
    fun restarted(): TripAdvisor = TripAdvisor(sameChart = sameChart)

    /** Ya se contestó: no se insiste. */
    fun answered(): TripAdvisor = copy(
        rejected = rejected + listOfNotNull(advice),
        startedAloneMs = startedAloneMs.takeIf { advice != TripAdvice.STARTED },
        advice = null,
    )

    /** Cuándo salió de donde estaba, si se mueve desde [movingMs]. */
    private fun departedMs(movingMs: Long): Long =
        lastRest?.takeIf { movingMs - it.atMs <= CASTING_OFF_MS }?.departureMs ?: movingMs

    /** Marcado a vela, y andando de un modo que a vela no se puede. */
    private fun looksLikeEngine(rig: Rig, sog: Double?, wind: TrueWind?): Boolean {
        if (rig.engineOn || sog == null || sog < MOVING_KNOTS) return false
        if (!rig.sails.isUp) return true
        val angle = wind?.angleDeg
        return wind != null && (wind.speedKnots < NO_WIND_KNOTS || (angle != null && abs(angle) < TOO_CLOSE_DEG))
    }

    private companion object {
        const val MOVING_KNOTS = 2.0
        const val START_MS = 60_000L

        /** Con el trazado de antes todavía prendido, alcanza con que no sea un salto del GPS. */
        const val CHARTING_MS = 10_000L

        /** Navionics, al abrirse o girar, puede mostrar un instante la pantalla sin el trazado. */
        const val CHART_CLEAR_MS = 5_000L

        /** Quieto todo esto, lo que venga es otra salida. */
        const val SETTLED_MS = 5 * 60_000L
        const val FINISH_MS = 3 * 60_000L
        const val FINISH_ALONE_MS = 10 * 60_000L
        const val ENGINE_MS = 60_000L
        const val AWAY_MILES = 0.3
        const val MOORED_MILES = 0.1

        /**
         * Unos 900 m: más que ir de punta a punta de un canal de clubes. Enterarse un poco tarde
         * no pierde nada, porque la salida empieza igual en la amarra.
         */
        const val OUTSIDE_MILES = 0.5

        /** Lo más que se tarda en salir por el canal. Después, es como un lugar que no conoce. */
        const val LEAVING_MS = RecentTrack.LENGTH_MS
        const val CASTING_OFF_MS = 5 * 60_000L
        const val APPEARS_MS = 5_000L
        const val NOTICE_MS = 10 * 60_000L
        const val NO_WIND_KNOTS = 2.0

        /** Ningún velero ciñe tanto. */
        const val TOO_CLOSE_DEG = 25.0
    }
}
