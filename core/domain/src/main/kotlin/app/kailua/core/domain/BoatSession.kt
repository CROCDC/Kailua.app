package app.kailua.core.domain

import app.kailua.core.nmea.NmeaParser
import app.kailua.core.nmea.ParseResult
import java.time.Instant

enum class LinkStatus { DISCONNECTED, WAITING_WIFI, CONNECTING, CONNECTED, RETRYING }

/** Una línea tal como llegó. Las que empiezan con `#` son eventos de la conexión. */
data class RawLine(val time: Instant, val text: String)

/** La conexión y todo lo que se sabe del barco. De acá leen todos los módulos. */
data class BoatSession(
    val source: DataSource = DataSource.LIVE,
    val link: LinkStatus = LinkStatus.DISCONNECTED,
    val lastDrop: CloseCause? = null,
    val connectedMs: Long? = null,
    val nowMs: Long = 0,
    val alignmentDeg: Double = 0.0,
    val diagnostics: Diagnostics = Diagnostics(startedMs = nowMs),
    val lines: List<RawLine> = emptyList(),
    /** Los archivos que se están grabando. Lo simulado y lo reproducido no se graba. */
    val recording: Set<String> = emptySet(),
    /** La grabación de esta conexión se terminó a mano: no se graba, y no es una falla. */
    val recordingEnded: Boolean = false,
    private val computer: BoatComputer = BoatComputer(source),
) {
    val isRecording: Boolean get() = recording.isNotEmpty()
    val boat: BoatState = computer.stateAt(nowMs, alignmentDeg)

    fun tick(nowMs: Long, alignmentDeg: Double): BoatSession = copy(nowMs = nowMs, alignmentDeg = alignmentDeg)

    fun on(event: SourceEvent, nowMs: Long, line: RawLine): BoatSession {
        val next = copy(nowMs = nowMs, lines = (lines + line).takeLast(MAX_LINES))
        return when (event) {
            SourceEvent.WaitingForWifi -> next.copy(link = LinkStatus.WAITING_WIFI, connectedMs = null)
            SourceEvent.Connecting -> next.copy(link = LinkStatus.CONNECTING, connectedMs = null)
            SourceEvent.Connected -> next.copy(link = LinkStatus.CONNECTED, connectedMs = nowMs)
            is SourceEvent.Closed -> next.copy(
                link = LinkStatus.RETRYING,
                lastDrop = event.cause,
                connectedMs = null,
                diagnostics = diagnostics.dropped(event.cause),
            )
            is SourceEvent.Line -> {
                val result = NmeaParser.parse(event.text)
                next.copy(
                    diagnostics = diagnostics.received(result, nowMs),
                    computer = if (result is ParseResult.Valid) computer.accept(result.sentence, nowMs) else computer,
                )
            }
        }
    }

    /** Cortada: quedan el diagnóstico y las líneas, no los datos. */
    fun disconnected(): BoatSession = copy(
        link = LinkStatus.DISCONNECTED,
        connectedMs = null,
        recording = emptySet(),
        recordingEnded = false,
        computer = BoatComputer(source),
    )

    private companion object {
        const val MAX_LINES = 500
    }
}
