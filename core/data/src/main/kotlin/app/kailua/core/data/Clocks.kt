package app.kailua.core.data

import java.time.Instant

/** Milisegundos que nunca retroceden: para medir edades, aunque cambie la hora del equipo. */
internal fun interface MonotonicClock {
    fun nowMs(): Long
}

/** La hora del equipo: para nombrar archivos y fechar el registro. */
internal fun interface WallClock {
    fun instant(): Instant
}
