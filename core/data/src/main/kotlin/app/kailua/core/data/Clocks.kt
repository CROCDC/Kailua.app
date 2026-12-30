package app.kailua.core.data

import kotlinx.coroutines.delay
import java.time.Instant

/** Milisegundos que nunca retroceden: para medir edades, aunque cambie la hora del equipo. */
internal fun interface MonotonicClock {
    fun nowMs(): Long
}

/** La hora del equipo: para nombrar archivos y fechar el registro. */
internal fun interface WallClock {
    fun instant(): Instant
}

/**
 * Una vez por segundo del reloj: esperar un segundo después de cada una se atrasaría de a poco
 * hasta saltearse alguna. Si el equipo estuvo dormido, las que no fueron no se inventan.
 */
internal suspend fun MonotonicClock.everySecond(action: suspend () -> Unit): Nothing {
    var next = nowMs()
    while (true) {
        do next += 1_000 while (next <= nowMs())
        while (nowMs() < next) delay(next - nowMs())
        action()
    }
}
