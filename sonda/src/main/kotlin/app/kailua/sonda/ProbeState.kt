package app.kailua.sonda

import app.kailua.core.nmea.ApparentWind
import app.kailua.core.nmea.Atmosphere
import app.kailua.core.nmea.NmeaParser
import app.kailua.core.nmea.OtherSentence
import app.kailua.core.nmea.ParseResult
import app.kailua.core.nmea.PositionFix
import app.kailua.sonda.link.CloseCause
import app.kailua.sonda.link.LinkEvent
import java.time.Duration
import java.time.LocalDateTime

enum class LinkStatus(val label: String) {
    STOPPED("Detenida"),
    WAITING_WIFI("Esperando WiFi"),
    CONNECTING("Conectando"),
    CONNECTED("Conectado"),
    RETRYING("Reintentando"),
}

/** Un dato y cuándo llegó. A los 3 s se ve viejo y a los 6 s deja de mostrarse. */
data class Reading<T : Any>(val value: T, val atMs: Long) {
    fun isStale(nowMs: Long): Boolean = nowMs - atMs >= STALE_MS
    fun isExpired(nowMs: Long): Boolean = nowMs - atMs >= EXPIRED_MS

    companion object {
        const val STALE_MS = 3_000L
        const val EXPIRED_MS = 6_000L
    }
}

fun <T : Any> Reading<T>?.current(nowMs: Long): Reading<T>? = this?.takeUnless { it.isExpired(nowMs) }

data class LogEntry(val atMs: Long, val text: String)

/**
 * Lo medido en un tramo de la prueba. Se compara la fase "la sonda sola" con la fase
 * "Navionics también conectado": si el gateway reparte las frases entre los dos clientes en
 * vez de duplicarlas, la conexión no se corta y solo se nota en las frases por segundo.
 */
data class Phase(
    val number: Int,
    val startedMs: Long,
    val lines: Int = 0,
    val byType: Map<String, Int> = emptyMap(),
    val badChecksums: Int = 0,
    val garbage: Int = 0,
    val drops: Map<CloseCause, Int> = emptyMap(),
    val longestGapMs: Long = 0,
    val lastLineMs: Long? = null,
    /** Paso entre horas GPS sucesivas: la frecuencia real del equipo, sin la demora de la red. */
    val gpsStepMs: LongRange? = null,
    val lastGpsTime: LocalDateTime? = null,
) {
    /** El silencio en curso también cuenta, incluso si todavía no llegó ninguna frase. */
    fun longestGapAt(nowMs: Long): Long = maxOf(longestGapMs, nowMs - (lastLineMs ?: startedMs))

    fun perSecond(count: Int, untilMs: Long): Double =
        if (untilMs > startedMs) count * 1000.0 / (untilMs - startedMs) else 0.0
}

/** Todo lo que se sabe de la prueba. Inmutable: cada evento da un estado nuevo. */
data class ProbeState(
    val status: LinkStatus = LinkStatus.STOPPED,
    val lastDrop: CloseCause? = null,
    val startedMs: Long = 0,
    val nowMs: Long = 0,
    val wind: Reading<ApparentWind>? = null,
    val fix: Reading<PositionFix>? = null,
    val connectedMs: Long = 0,
    val anemometer: Anemometer = Anemometer(),
    val phases: List<Phase> = emptyList(),
    val recentLinesMs: List<Long> = emptyList(),
    val log: List<LogEntry> = emptyList(),
) {
    val running: Boolean get() = status != LinkStatus.STOPPED

    val linesPerSecond: Double
        get() = recentLinesMs.count { nowMs - it < RECENT_MS } * 1000.0 / RECENT_MS

    fun tick(nowMs: Long): ProbeState = if (running) copy(nowMs = nowMs) else this

    fun mark(nowMs: Long): ProbeState {
        val next = Phase(number = phases.size + 1, startedMs = nowMs)
        return copy(nowMs = nowMs, phases = phases.closeLast(nowMs) + next).logged(nowMs, "Empieza la fase ${next.number}")
    }

    fun stopped(nowMs: Long): ProbeState = copy(
        status = LinkStatus.STOPPED,
        nowMs = nowMs,
        wind = null,
        fix = null,
        phases = phases.closeLast(nowMs),
        recentLinesMs = emptyList(),
    ).logged(nowMs, "Detenida")

    fun on(event: LinkEvent, nowMs: Long): ProbeState = when (event) {
        LinkEvent.WaitingForWifi -> moved(LinkStatus.WAITING_WIFI, nowMs)
        LinkEvent.Connecting -> moved(LinkStatus.CONNECTING, nowMs)
        LinkEvent.Connected -> moved(LinkStatus.CONNECTED, nowMs).copy(connectedMs = nowMs)
        is LinkEvent.Line -> received(event.text, nowMs)
        is LinkEvent.Closed -> copy(status = LinkStatus.RETRYING, lastDrop = event.cause, nowMs = nowMs)
            .updatingPhase { it.copy(drops = it.drops.plusOne(event.cause)) }
            .logged(nowMs, "Corte: ${event.cause.label}")
    }

    private fun moved(to: LinkStatus, nowMs: Long) = copy(status = to, nowMs = nowMs).logged(nowMs, to.label)

    private fun received(line: String, nowMs: Long): ProbeState {
        val counted = copy(
            nowMs = nowMs,
            recentLinesMs = recentLinesMs.filter { nowMs - it < RECENT_MS } + nowMs,
        ).updatingPhase {
            it.copy(lines = it.lines + 1, longestGapMs = it.longestGapAt(nowMs), lastLineMs = nowMs)
        }
        return when (val result = NmeaParser.parse(line)) {
            ParseResult.BadChecksum -> counted.updatingPhase { it.copy(badChecksums = it.badChecksums + 1) }
            ParseResult.NotASentence -> counted.updatingPhase { it.copy(garbage = it.garbage + 1) }
            is ParseResult.Valid -> {
                val sentence = result.sentence
                val typed = counted.updatingPhase { it.copy(byType = it.byType.plusOne(sentence.type)) }
                when (sentence) {
                    is ApparentWind -> typed.copy(
                        wind = Reading(sentence, nowMs),
                        anemometer = anemometer.withWind(sentence),
                    )
                    is Atmosphere -> typed.copy(anemometer = anemometer.withAir(sentence, nowMs))
                    is PositionFix -> typed.copy(fix = Reading(sentence, nowMs))
                        .updatingPhase { it.withGpsTime(sentence.timeUtc) }
                    is OtherSentence ->
                        if (sentence.type == "MWV") typed.copy(anemometer = anemometer.copy(invalidWindMs = nowMs)) else typed
                }
            }
        }
    }

    private fun Phase.withGpsTime(time: LocalDateTime?): Phase {
        if (time == null) return this
        val step = lastGpsTime?.let { Duration.between(it, time).toMillis() }?.takeIf { it > 0 }
        val range = when {
            step == null -> gpsStepMs
            gpsStepMs == null -> step..step
            else -> minOf(gpsStepMs.first, step)..maxOf(gpsStepMs.last, step)
        }
        return copy(lastGpsTime = time, gpsStepMs = range)
    }

    private fun updatingPhase(change: (Phase) -> Phase) = copy(phases = phases.dropLast(1) + change(phases.last()))

    private fun logged(nowMs: Long, text: String) = copy(log = (log + LogEntry(nowMs, text)).takeLast(MAX_LOG))

    companion object {
        const val RECENT_MS = 10_000L
        const val MAX_LOG = 300

        fun started(nowMs: Long) = ProbeState(
            status = LinkStatus.WAITING_WIFI,
            startedMs = nowMs,
            nowMs = nowMs,
            phases = listOf(Phase(number = 1, startedMs = nowMs)),
        ).logged(nowMs, "Empieza la fase 1")

        private fun List<Phase>.closeLast(nowMs: Long) =
            dropLast(1) + last().let { it.copy(longestGapMs = it.longestGapAt(nowMs)) }

        private fun <K> Map<K, Int>.plusOne(key: K) = this + (key to getOrDefault(key, 0) + 1)
    }
}
