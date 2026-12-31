package app.kailua.core.domain.river

import kotlinx.coroutines.flow.StateFlow

/**
 * Un lugar del que se sabe la marea.
 *
 * @property short el nombre para un botón.
 * @property wind el aeropuerto más cercano, que es donde se mide el viento.
 * @property surgeDelayMs lo que tarda en llegar a San Fernando lo que el viento le hace al agua acá. Medido comparando los
 *   mareógrafos entre sí: la crecida entra por el Norden y sube.
 * @property zero desde dónde se cuentan los metros. No es el mismo en todos: no se comparan entre sí ni con la carta.
 * @property alertMeters desde qué altura el INA la considera una crecida, o null si no lo dice.
 * @property measured si alguien publica su altura en el momento.
 */
enum class TideStation(
    val title: String,
    val short: String,
    val wind: WindStation,
    val latitude: Double,
    val longitude: Double,
    val surgeDelayMs: Long,
    val zero: String,
    val alertMeters: Double? = null,
    val measured: Boolean = true,
) {
    SAN_FERNANDO("San Fernando", "S. Fernando", WindStation.SAN_FERNANDO, -34.43, -58.55, 0, "el cero de la escala de San Fernando", alertMeters = 3.0),
    BUENOS_AIRES("Buenos Aires", "Bs. Aires", WindStation.AEROPARQUE, -34.56, -58.40, HOUR_MS, "el cero de la escala de Buenos Aires", alertMeters = 3.3),
    NORDEN("Pilote Norden", "Norden", WindStation.COLONIA, -34.63, -57.93, 2 * HOUR_MS, "el plano de reducción de sondajes"),

    /** Nadie publica su altura en el momento, pero copia a la del Norden media hora después, con 4 cm de diferencia. */
    COLONIA("Colonia", "Colonia", WindStation.COLONIA, -34.47, -57.85, 3 * HOUR_MS / 2, "el cero de la CARP en Colonia", measured = false),
}

/** La altura del agua, medida o prevista. */
data class WaterLevel(val atMs: Long, val meters: Double)

/** El pronóstico del INA para San Fernando, que ya tiene en cuenta el viento que viene. */
data class LevelForecast(val issuedMs: Long, val levels: List<WaterLevel>)

/** @property fromDeg de dónde viene, o null si es variable. */
data class WindReading(val atMs: Long, val knots: Double, val gustKnots: Double?, val fromDeg: Double?)

/** Los aeropuertos de la costa, que informan el viento cada hora, y antes si cambia. */
enum class WindStation(val title: String, val code: String) {
    AEROPARQUE("Aeroparque", "SABE"),
    SAN_FERNANDO("San Fernando", "SADF"),
    COLONIA("Colonia", "SUCA"),
}

/** Lo último que se bajó, aunque sea viejo: cada dato dice de cuándo es. */
data class RiverReport(
    val levels: Map<TideStation, List<WaterLevel>> = emptyMap(),
    val levelForecast: LevelForecast? = null,
    val wind: Map<WindStation, WindReading> = emptyMap(),
    val windForecast: Map<TideStation, List<WindReading>> = emptyMap(),
) {
    /** El viento en el aeropuerto más cercano a [station], si es de estas horas: uno viejo no se muestra como el de ahora. */
    fun windNow(station: TideStation, nowMs: Long): WindReading? = wind[station.wind]?.takeIf { nowMs - it.atMs < WIND_VALID_MS }

    private companion object {
        const val WIND_VALID_MS = 3 * HOUR_MS
    }
}

/** De dónde sale cada cosa. Si una no contesta, las otras siguen. */
enum class RiverSource(val label: String) {
    LEVELS("la altura del río"),
    LEVEL_FORECAST("el pronóstico de altura"),
    WIND("el viento medido"),
    WIND_FORECAST("el pronóstico de viento"),
}

/**
 * @property failed lo que no se pudo bajar la última vez que se intentó.
 * @property updatedMs la última vez que se bajó todo, o null si nunca.
 */
data class RiverState(
    val report: RiverReport = RiverReport(),
    val refreshing: Boolean = false,
    val failed: Set<RiverSource> = emptySet(),
    val updatedMs: Long? = null,
)

/** El río, de internet. Lo bajado queda guardado y se ve sin señal. */
interface RiverRepository {
    val state: StateFlow<RiverState>

    /** Trae lo guardado, sin usar internet. Hace falta una sola vez: después no hace nada. */
    suspend fun load()

    /** Vuelve cuando terminó, haya podido o no. Antes trae lo guardado. No hace nada si ya está en eso. */
    suspend fun refresh()
}

/** Lo publican cada una hora, más o menos: pedirlo más seguido no trae nada nuevo. */
private const val FRESH_MS = 10 * 60_000L

/** Baja todo de nuevo, salvo que se haya bajado recién. */
suspend fun RiverRepository.refreshIfOld(nowMs: Long) {
    val updatedMs = state.value.updatedMs
    if (updatedMs == null || nowMs - updatedMs >= FRESH_MS) refresh()
}

internal const val HOUR_MS = 3_600_000L
