package app.kailua.feature.trips.report

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.floor

/** Un eje de números, con sus marcas redondas. */
internal data class Scale(val from: Double, val to: Double, val step: Double) {
    /** Qué parte del eje es [value], de 0 a 1. */
    fun share(value: Double): Float = ((value - from) / (to - from)).toFloat()

    val marks: List<Double> get() {
        val first = ceil(from / step).toInt()
        return (first..floor(to / step).toInt()).map { it * step }
    }
}

/** De cero a un poco más que [top]. */
internal fun scaleTo(top: Double): Scale {
    val step = KNOT_STEPS.first { top / it <= MOST_MARKS || it == KNOT_STEPS.last() }
    return Scale(0.0, ceil(top / step).coerceAtLeast(1.0) * step, step)
}

private val KNOT_STEPS = listOf(1.0, 2.0, 5.0, 10.0, 20.0, 50.0)
private const val MOST_MARKS = 5

/** Las horas redondas entre [fromMs] y [toMs], a lo sumo [most], según el reloj de donde está el equipo. */
internal fun clockMarks(fromMs: Long, toMs: Long, most: Int): List<Long> {
    val step = CLOCK_STEPS.first { (toMs - fromMs) / it.toMillis() < most || it == CLOCK_STEPS.last() }.toMillis()
    val midnight = Instant.ofEpochMilli(fromMs).atZone(ZoneId.systemDefault()).truncatedTo(ChronoUnit.DAYS).toInstant().toEpochMilli()
    val first = midnight + (fromMs - midnight + step - 1) / step * step
    return (first..toMs step step).take(most)
}

private val CLOCK_STEPS = listOf(1L, 2, 5, 10, 15, 30).map(Duration::ofMinutes) + listOf(1L, 2, 3, 6, 12).map(Duration::ofHours) +
    listOf(1L, 2, 7, 30, 365).map(Duration::ofDays)
