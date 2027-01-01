package app.kailua.core.domain.trips

import app.kailua.core.domain.meanAngle
import app.kailua.core.domain.normalize180

/**
 * El resumen de una salida terminada.
 *
 * @property sailingMs solo a vela. Ni esto ni [engineMs], con cualquier motor, cuentan los huecos: [gapMs].
 * @property maxSogKnots sostenida 10 segundos: un salto del GPS no es un récord.
 * @property minTwsKnots y [maxTwsKnots] dejan afuera el 5 % de cada punta. Null si no hubo viento.
 */
data class TripSummary(
    val trip: Trip,
    val miles: Double = 0.0,
    val sailingMs: Long = 0,
    val engineMs: Long = 0,
    val gapMs: Long = 0,
    val averageSogKnots: Double? = null,
    val maxSogKnots: Double? = null,
    val minTwsKnots: Double? = null,
    val maxTwsKnots: Double? = null,
    val steadyMs: Long = 0,
) {
    val durationMs: Long get() = (trip.endedMs ?: trip.startedMs) - trip.startedMs
}

/** Todo lo que se muestra de una salida, calculado de lo crudo. */
class TripAnalysis(val record: TripRecord, private val alignmentDeg: Double) {
    val track: List<TrackPoint> = record.track(alignmentDeg)
    val legs: List<SteadyLeg> = track.steadyLegs()
    val summary: TripSummary = summarize()
    val ais: TripAis? = record.samples.ais()

    /** La salida contada por lo que se marcó: nunca vacía, empieza con cómo salió. */
    val stages: List<TripStage> = stages()

    /** Con el fuera de borda y sin velas. Como [sailingWithOutboardMs], es parte de [TripSummary.engineMs]. */
    val outboardMs: Long = millis { it.engine == Engine.OUTBOARD && !it.sails.isUp }
    val sailingWithOutboardMs: Long = millis { it.engine == Engine.OUTBOARD && it.sails.isUp }

    /** De una en curso, hasta su última muestra. */
    val durationMs: Long get() = (record.trip.endedMs ?: record.samples.lastOrNull()?.atMs ?: record.trip.startedMs) - record.trip.startedMs

    /** Cuándo terminó, o hasta cuándo se sabe. */
    val endMs: Long get() = record.trip.startedMs + durationMs

    /** Lo que se sabe del barco en ese momento. Null en un hueco, o antes de que llegue el primer dato. */
    fun at(atMs: Long): TrackPoint? = track.getOrNull(track.firstAt(atMs + 1) - 1)?.takeIf { atMs - it.sample.atMs <= GAP_MS }

    /** El ángulo del viento aparente con el anemómetro ya alineado, de −180 a 180. */
    fun awaDeg(point: TrackPoint): Double? = point.sample.awaDeg?.let { normalize180(it + alignmentDeg) }

    private fun stages(): List<TripStage> {
        val changes = record.events.rigChanges(record.trip.startedMs)
        var rig = Rig()
        return changes.mapIndexed { index, change ->
            rig += change
            val toMs = maxOf(changes.getOrNull(index + 1)?.atMs ?: endMs, change.atMs)
            val points = track.firstAt(change.atMs) until track.firstAt(toMs)
            TripStage(
                change = change,
                rig = rig,
                toMs = toMs,
                miles = points.sumOf { if (it < track.lastIndex) milesBetween(track[it].sample, track[it + 1].sample) else 0.0 },
                averageSogKnots = points.mapNotNull { track[it].sogKnots }.averageOrNull(),
                averageTwsKnots = points.mapNotNull { track[it].trueWind?.speedKnots }.averageOrNull(),
                windDirectionDeg = meanAngle(points.mapNotNull { track[it].trueWind?.directionDeg }),
            )
        }
    }

    private fun millis(counts: (Rig) -> Boolean): Long =
        track.zipWithNext { from, to -> if (!to.afterGap && counts(from.rig)) to.sample.atMs - from.sample.atMs else 0 }.sum()

    private fun summarize(): TripSummary {
        var miles = 0.0
        var sailingMs = 0L
        var engineMs = 0L
        var recordedMs = 0L
        track.zipWithNext { from, to ->
            miles += milesBetween(from.sample, to.sample)
            if (!to.afterGap) {
                val elapsed = to.sample.atMs - from.sample.atMs
                recordedMs += elapsed
                if (from.rig.engineOn) engineMs += elapsed else if (from.rig.sails.isUp) sailingMs += elapsed
            }
        }
        val sogs = track.mapNotNull { it.sogKnots }
        val winds = track.mapNotNull { it.trueWind?.speedKnots }.sorted()
        return TripSummary(
            trip = record.trip,
            miles = miles,
            sailingMs = sailingMs,
            engineMs = engineMs,
            gapMs = (durationMs - recordedMs).takeIf { it > GAP_MS } ?: 0,
            averageSogKnots = sogs.averageOrNull(),
            maxSogKnots = sogs.maxOrNull(),
            minTwsKnots = winds.percentile(5),
            maxTwsKnots = winds.percentile(95),
            steadyMs = legs.sumOf { it.toMs - it.fromMs },
        )
    }
}

fun List<Double>.averageOrNull(): Double? = if (isEmpty()) null else average()

/** De una lista ordenada. */
internal fun List<Double>.percentile(percent: Int): Double? =
    if (isEmpty()) null else this[Math.round((size - 1) * percent / 100.0).toInt()]
