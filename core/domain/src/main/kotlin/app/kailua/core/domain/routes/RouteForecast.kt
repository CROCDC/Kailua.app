package app.kailua.core.domain.routes

import app.kailua.core.domain.meanAngle
import app.kailua.core.domain.river.RiverRepository
import app.kailua.core.domain.river.WindReading
import app.kailua.core.domain.trips.milesBetween
import app.kailua.core.nmea.GeoPoint
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.ceil

/**
 * El viento pronosticado para una hora, juntando varios modelos.
 *
 * @property knots el promedio de los modelos.
 * @property gustKnots la racha más fuerte que da alguno.
 * @property fromDeg de dónde viene, o null si los modelos no dicen lo mismo.
 * @property lowestKnots lo que dice el modelo que da menos; [highestKnots], el que da más.
 */
data class ForecastWind(
    val atMs: Long,
    val knots: Double,
    val gustKnots: Double?,
    val fromDeg: Double?,
    val lowestKnots: Double = knots,
    val highestKnots: Double = knots,
) {
    /** Con esta diferencia, el promedio solo no alcanza para decidir. */
    val isDisputed: Boolean get() = highestKnots - lowestKnots >= DISPUTED_KNOTS

    companion object {
        private const val DISPUTED_KNOTS = 5.0

        /** @param models lo que dice cada modelo de la misma hora. Al menos uno. */
        fun of(models: List<WindReading>) = ForecastWind(
            atMs = models.first().atMs,
            knots = models.map { it.knots }.average(),
            gustKnots = models.mapNotNull { it.gustKnots }.maxOrNull(),
            fromDeg = meanAngle(models.mapNotNull { it.fromDeg }),
            lowestKnots = models.minOf { it.knots },
            highestKnots = models.maxOf { it.knots },
        )
    }
}

data class PlaceForecast(val position: GeoPoint, val hours: List<ForecastWind>)

/**
 * El pronóstico a lo largo de una derrota, tal como estaba al bajarlo.
 *
 * @property currents puede ser de una bajada anterior, si la última vez no se pudo.
 */
data class RouteForecast(val downloadedMs: Long, val places: List<PlaceForecast>, val currents: List<PlaceCurrent> = emptyList()) {

    /** El del lugar más cercano y la hora más cercana. Null si no llega hasta esa hora: no se estira. */
    fun at(position: GeoPoint, atMs: Long): ForecastWind? = places.minByOrNull { milesBetween(it.position, position) }
        ?.hours?.minByOrNull { abs(it.atMs - atMs) }
        ?.takeIf { abs(it.atMs - atMs) <= HALF_HOUR_MS }

    private companion object {
        const val HALF_HOUR_MS = 30 * 60_000L
    }
}

/** @property failed no se pudo bajar la última vez que se intentó. Lo anterior queda. */
data class RouteForecastState(val forecast: RouteForecast? = null, val refreshing: Boolean = false, val failed: Boolean = false)

/** El viento que viene en cada derrota. De internet, y guardado: sin señal se ve lo último que se bajó. */
interface RouteForecastRepository {
    fun forecast(routeId: Long): Flow<RouteForecastState>

    /** Vuelve cuando terminó, haya podido o no. No hace nada si ya está en eso. */
    suspend fun refresh(route: Route)
}

/** Mantiene al día lo que hace falta de internet para una derrota: el pronóstico, y la marea para la corriente. */
class RouteFreshness @Inject constructor(private val forecasts: RouteForecastRepository, private val river: RiverRepository) {

    suspend fun refresh(route: Route) = coroutineScope {
        launch { river.refresh() }
        forecasts.refresh(route)
    }

    /** Hasta que se cancele. Los modelos salen cada seis horas: pedirlo más seguido no trae nada nuevo. */
    suspend fun keep(route: Route, nowMs: () -> Long): Nothing {
        while (true) {
            val ageMs = forecasts.forecast(route.id).first().forecast?.let { nowMs() - it.downloadedMs }
            if (ageMs == null || ageMs >= FRESH_MS) refresh(route)
            delay(RETRY_MS)
        }
    }

    private companion object {
        const val FRESH_MS = 30 * 60_000L
        const val RETRY_MS = 5 * 60_000L
    }
}

/** De qué lugares hace falta el pronóstico: las dos puntas, y uno cada tanto. */
fun Route.forecastPlaces(): List<GeoPoint> {
    val legs = ceil(miles / PLACE_MILES).toInt().coerceIn(1, MAX_PLACES - 1)
    return (0..legs).map { place(miles * it / legs).position }
}

/** Los modelos tienen un punto cada 10 o 25 km: pedir más cerca trae lo mismo. */
private const val PLACE_MILES = 5.0
private const val MAX_PLACES = 12
