package app.kailua.core.domain.river

import kotlin.math.abs

enum class TideTrend { RISING, FALLING, STEADY }

/** En qué se apoya la altura que se muestra, de lo mejor a lo peor. */
enum class TideBasis {
    /** El pronóstico del INA, corregido con lo último medido. */
    FORECAST,

    /** La marea de la luna, corregida con lo último medido. No sabe del viento que viene. */
    MEASURED,

    /** Solo la luna: el viento puede cambiarla en más de medio metro. */
    MOON_ONLY,
}

/**
 * Hasta dónde llega el agua y cuándo.
 *
 * @property high pleamar; si no, bajamar.
 * @property marginMeters nueve de cada diez veces el agua queda a menos de esto.
 */
data class TideTurn(val high: Boolean, val atMs: Long, val meters: Double, val marginMeters: Double)

/**
 * Cómo está el agua y qué va a hacer.
 *
 * @property nowMeters calculada para este momento: la última medida suele tener una hora.
 * @property ratePerHour metros por hora, para arriba o para abajo.
 * @property turns las próximas pleamares y bajamares.
 * @property curve lo que viene, cada [STEP_MS].
 * @property history lo medido en las últimas horas.
 * @property alertAtMs cuándo pasaría la altura de crecida, o null si no la pasa.
 */
data class TideOutlook(
    val station: TideStation,
    val nowMs: Long,
    val nowMeters: Double,
    val ratePerHour: Double,
    val basis: TideBasis,
    val turns: List<TideTurn>,
    val curve: List<WaterLevel>,
    val history: List<WaterLevel>,
    val alertAtMs: Long?,
) {
    /** La última medida, o null si no hay ninguna de estas horas. */
    val measured: WaterLevel? get() = history.lastOrNull()

    val trend: TideTrend
        get() = when {
            abs(ratePerHour) < STEADY_PER_HOUR -> TideTrend.STEADY
            ratePerHour > 0 -> TideTrend.RISING
            else -> TideTrend.FALLING
        }

    companion object {
        const val STEP_MS = 6 * 60_000L
        const val HORIZON_MS = 30 * HOUR_MS
        const val HISTORY_MS = 12 * HOUR_MS

        /** Lo mismo que usa el SHN para decir «estable». */
        private const val STEADY_PER_HOUR = 0.02

        fun of(station: TideStation, report: RiverReport, nowMs: Long): TideOutlook {
            val level = LevelModel(station, report, nowMs)
            val curve = (0..HORIZON_MS / STEP_MS).map { nowMs + it * STEP_MS }.map { WaterLevel(it, level.at(it)) }
            return TideOutlook(
                station = station,
                nowMs = nowMs,
                nowMeters = curve.first().meters,
                ratePerHour = (level.at(nowMs + HOUR_MS / 4) - level.at(nowMs - HOUR_MS / 4)) * 2,
                basis = level.basis,
                turns = curve.turns().map { (high, at) -> TideTurn(high, at.atMs, at.meters, level.margin(at.atMs)) },
                curve = curve,
                history = report.levels[station].orEmpty().filter { it.atMs in nowMs - HISTORY_MS..nowMs },
                alertAtMs = station.alertMeters?.let { alert -> curve.firstOrNull { it.meters >= alert }?.atMs },
            )
        }
    }
}

/**
 * La altura en cualquier momento: la marea de la luna, más lo que le hace el viento.
 *
 * Lo del viento es la diferencia entre lo medido y la luna. Vale de a poco menos cuanto más lejos se mira, y si sube o baja
 * se la sigue un rato. Los números de [Fade] y de [margin] salen de probar así las mediciones de todo 2026, que no se usaron
 * para el ajuste de prueba: `tools/mareas/ajuste.py`.
 *
 * Con el pronóstico del INA se parte de él, y lo medido corrige lo que le esté errando.
 */
private class LevelModel(private val station: TideStation, report: RiverReport, nowMs: Long) {

    private val moon = TideConstants.STATIONS.getValue(station)

    /** De dónde se toma lo medido: Colonia, del Norden. */
    private val reference = if (station.measured) station else TideStation.NORDEN
    private val delayMs = reference.surgeDelayMs - station.surgeDelayMs

    private val forecast: List<WaterLevel>? = report.levelForecast?.takeIf {
        nowMs - it.issuedMs < FORECAST_VALID_MS && it.levels.isNotEmpty() &&
            it.levels.first().atMs <= nowMs && it.levels.last().atMs >= nowMs + TideOutlook.HORIZON_MS + station.surgeDelayMs
    }?.levels

    private val residuals: List<WaterLevel> = report.levels[reference].orEmpty().filter { it.atMs <= nowMs }.map {
        val atMs = it.atMs + delayMs
        WaterLevel(atMs, it.meters - TideConstants.STATIONS.getValue(reference).at(it.atMs) - (forecastSurge(atMs) ?: 0.0))
    }
    private val last: WaterLevel? = residuals.lastOrNull()?.takeIf { nowMs - it.atMs < FADED_MS }

    /** Lo que cambió en la última hora medida. */
    private val change: Double = last?.let { last ->
        residuals.lastOrNull { it.atMs in last.atMs - 3 * HOUR_MS / 2..last.atMs - HOUR_MS / 2 }
            ?.let { (last.meters - it.meters) * HOUR_MS / (last.atMs - it.atMs) }
    } ?: 0.0

    val basis = when {
        forecast != null -> TideBasis.FORECAST
        last != null -> TideBasis.MEASURED
        else -> TideBasis.MOON_ONLY
    }

    fun at(ms: Long): Double = moon.at(ms) + (forecastSurge(ms) ?: 0.0) + correction(ms)

    fun margin(ms: Long): Double {
        val measured = last?.let { MARGIN.at(hoursSince(it, ms)) } ?: MARGIN.last
        return if (forecast == null) measured else minOf(measured, FORECAST_MARGIN)
    }

    private fun correction(ms: Long): Double {
        val last = last ?: return 0.0
        val hours = hoursSince(last, ms)
        return if (forecast != null) last.meters * FORECAST_FADE.at(hours) else last.meters * FADE.at(hours) + change * DRIFT.at(hours)
    }

    private fun hoursSince(level: WaterLevel, ms: Long) = (ms - level.atMs).coerceAtLeast(0) / HOUR_MS.toDouble()

    /** Lo que el INA espera que el viento le haga al agua, traído de San Fernando con lo que tarda en llegar. */
    private fun forecastSurge(ms: Long): Double? {
        val levels = forecast ?: return null
        val there = ms + station.surgeDelayMs
        val next = levels.indexOfFirst { it.atMs >= there }.takeIf { it >= 0 } ?: return null
        return if (next == 0) surgeOf(levels[0]).takeIf { levels[0].atMs == there } else {
            val (from, to) = levels[next - 1] to levels[next]
            val part = (there - from.atMs) / (to.atMs - from.atMs).toDouble()
            surgeOf(from) * (1 - part) + surgeOf(to) * part
        }
    }

    private fun surgeOf(level: WaterLevel) = level.meters - TideConstants.STATIONS.getValue(TideStation.SAN_FERNANDO).at(level.atMs)

    /** Un valor según las horas que pasaron desde lo medido. */
    private class ByHours(private vararg val points: Pair<Double, Double>) {
        val last: Double get() = points.last().second

        fun at(hours: Double): Double {
            val next = points.indexOfFirst { it.first >= hours }
            if (next < 0) return last
            if (next == 0) return points[0].second
            val (from, to) = points[next - 1] to points[next]
            return from.second + (to.second - from.second) * (hours - from.first) / (to.first - from.first)
        }
    }

    private companion object {
        const val FADED_MS = 36 * HOUR_MS
        const val FORECAST_VALID_MS = 48 * HOUR_MS

        val FADE = ByHours(0.0 to 1.0, 1.0 to 0.97, 2.0 to 0.94, 3.0 to 0.90, 4.0 to 0.86, 6.0 to 0.76, 9.0 to 0.61, 12.0 to 0.47, 18.0 to 0.25, 24.0 to 0.15, 36.0 to 0.0)
        val DRIFT = ByHours(0.0 to 0.0, 1.0 to 0.6, 2.0 to 0.9, 3.0 to 1.1, 4.0 to 1.2, 6.0 to 1.4, 9.0 to 1.5, 12.0 to 1.5, 18.0 to 0.7, 24.0 to 0.35, 36.0 to 0.0)
        val MARGIN = ByHours(0.0 to 0.05, 1.0 to 0.13, 2.0 to 0.25, 3.0 to 0.32, 4.0 to 0.39, 6.0 to 0.47, 9.0 to 0.56, 12.0 to 0.63, 18.0 to 0.74, 24.0 to 0.76, 36.0 to 0.78)

        /** El error del INA dura menos: a las seis horas queda un tercio. Más de golpe, dibujaría bajamares que no existen. */
        val FORECAST_FADE = ByHours(0.0 to 1.0, 1.0 to 0.95, 2.0 to 0.85, 3.0 to 0.70, 4.0 to 0.55, 6.0 to 0.35, 9.0 to 0.17, 12.0 to 0.09, 24.0 to 0.0)

        /** La franja que publica el INA para su propio pronóstico, un poco agrandada para los otros lugares. */
        const val FORECAST_MARGIN = 0.45
    }
}

/** Una vuelta de menos de 15 cm no es una pleamar ni una bajamar: en el río hay muchas. */
private const val TURN_METERS = 0.15

/** Dónde el agua deja de subir o de bajar: si es una pleamar, y cuándo. La punta de la curva no cuenta. */
internal fun List<WaterLevel>.turns(): List<Pair<Boolean, WaterLevel>> {
    val found = mutableListOf<Pair<Boolean, WaterLevel>>()
    var low = first()
    var high = first()
    var rising: Boolean? = null
    for (level in this) {
        if (level.meters > high.meters) high = level
        if (level.meters < low.meters) low = level
        if (rising != true && level.meters - low.meters >= TURN_METERS) {
            if (rising != null || straightTo(low)) found += false to low
            rising = true
            high = level
        } else if (rising != false && high.meters - level.meters >= TURN_METERS) {
            if (rising != null || straightTo(high)) found += true to high
            rising = false
            low = level
        }
    }
    return found
}

/** Si va derecho hasta ahí. Si antes amagó para el otro lado, es una ondulación, y no la próxima marea. */
private fun List<WaterLevel>.straightTo(turn: WaterLevel): Boolean {
    val start = first()
    val down = turn.meters < start.meters
    return turn != start && takeWhile { it != turn }.none { (it.meters - start.meters) * (if (down) 1 else -1) > WIGGLE_METERS }
}

private const val WIGGLE_METERS = 0.01
