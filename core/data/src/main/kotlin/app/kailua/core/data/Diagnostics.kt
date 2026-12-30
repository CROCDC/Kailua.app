package app.kailua.core.data

import app.kailua.core.data.source.CloseCause
import app.kailua.core.domain.AnemometerCheck
import app.kailua.core.nmea.NmeaParser
import app.kailua.core.nmea.ParseResult
import app.kailua.core.nmea.PositionFix
import java.time.Duration
import java.time.LocalDateTime

/** La salud de la conexión: qué llega, con qué frecuencia y qué se descarta. */
data class Diagnostics(
    val startedMs: Long,
    val badChecksums: Int = 0,
    val garbage: Int = 0,
    val drops: Map<CloseCause, Int> = emptyMap(),
    /** Paso entre horas GPS sucesivas: la frecuencia real del equipo, sin la demora de la red. */
    val gpsStepMs: LongRange? = null,
    val anemometer: AnemometerCheck = AnemometerCheck(),
    private val lastGpsTime: LocalDateTime? = null,
    private val recent: List<Pair<Long, String>> = emptyList(),
) {
    /** Frases por segundo de cada tipo, sobre los últimos 30 s, de la más frecuente a la menos. */
    fun ratesAt(nowMs: Long): List<Pair<String, Double>> {
        val seconds = (nowMs - startedMs).coerceIn(1_000, RATE_WINDOW_MS) / 1000.0
        return recent.filter { nowMs - it.first < RATE_WINDOW_MS }
            .groupingBy { it.second }.eachCount().toList()
            .sortedByDescending { it.second }
            .map { (type, count) -> type to count / seconds }
    }

    fun received(result: ParseResult, nowMs: Long): Diagnostics = when (result) {
        ParseResult.BadChecksum -> copy(badChecksums = badChecksums + 1)
        ParseResult.NotASentence -> copy(garbage = garbage + 1)
        is ParseResult.Valid -> copy(
            recent = recent.filter { nowMs - it.first < RATE_WINDOW_MS } + (nowMs to result.sentence.type),
            anemometer = anemometer.accept(result.sentence, nowMs),
        ).withGpsTime((result.sentence as? PositionFix)?.timeUtc)
    }

    fun dropped(cause: CloseCause): Diagnostics = copy(drops = drops + (cause to drops.getOrDefault(cause, 0) + 1))

    private fun withGpsTime(time: LocalDateTime?): Diagnostics {
        if (time == null) return this
        val step = lastGpsTime?.let { Duration.between(it, time).toMillis() }?.takeIf { it > 0 }
        val range = when {
            step == null -> gpsStepMs
            gpsStepMs == null -> step..step
            else -> minOf(gpsStepMs.first, step)..maxOf(gpsStepMs.last, step)
        }
        return copy(lastGpsTime = time, gpsStepMs = range)
    }

    private companion object {
        const val RATE_WINDOW_MS = 30_000L
    }
}
