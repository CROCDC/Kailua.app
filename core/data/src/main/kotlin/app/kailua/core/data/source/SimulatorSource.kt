package app.kailua.core.data.source

import app.kailua.core.domain.SourceEvent
import app.kailua.core.domain.sim.BoatSimulator
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.time.LocalDateTime

/** Navegación simulada, a ritmo real: las frases que mandarían los equipos, segundo a segundo. */
internal fun simulatorSource(startUtc: LocalDateTime): Flow<SourceEvent> = flow {
    val simulator = BoatSimulator(startUtc)
    emit(SourceEvent.Connected)
    while (true) {
        simulator.next().nmea().forEach { emit(SourceEvent.Line(it)) }
        delay(1_000)
    }
}
