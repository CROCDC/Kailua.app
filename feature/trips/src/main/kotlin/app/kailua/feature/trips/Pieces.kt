package app.kailua.feature.trips

import app.kailua.core.domain.trips.TrackPoint
import app.kailua.core.domain.trips.TripAnalysis

private const val SHORTEST_PIECE_MS = 5_000L

/**
 * La salida en pedacitos iguales, a lo sumo [most]: tantos como se distinguen al dibujarla. De cada uno, lo que dice
 * [of]; null donde no hay datos.
 */
internal fun <T : Any> TripAnalysis.pieces(most: Int, of: (List<TrackPoint>) -> T?): List<T?> {
    val count = (durationMs / SHORTEST_PIECE_MS).coerceAtMost(most.toLong()).toInt()
    if (count == 0) return emptyList()
    val points = track.groupBy { ((it.sample.atMs - record.trip.startedMs) * count / durationMs).toInt().coerceIn(0, count - 1) }
    return List(count) { points[it]?.let(of) }.takeIf { pieces -> pieces.any { it != null } }.orEmpty()
}

/** Los ratos seguidos que se dibujan de un trazo: no saltan un hueco, ni juntan los que no son [alike]. */
internal fun <T : Any> List<T?>.runs(alike: (T, T) -> Boolean): List<IntRange> {
    val runs = mutableListOf<IntRange>()
    forEachIndexed { index, piece ->
        if (piece == null) return@forEachIndexed
        val before = getOrNull(index - 1)
        if (before != null && alike(before, piece)) runs[runs.lastIndex] = runs.last().first..index else runs += index..index
    }
    return runs
}
