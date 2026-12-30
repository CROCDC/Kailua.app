package app.kailua.core.domain.trips

/**
 * Cómo anduvo el AIS en una salida.
 *
 * @property sent las veces que emitió, y [lastSentMs] la última.
 * @property maxHeard los barcos que llegó a escuchar en 10 minutos.
 * @property silence lo más largo que pasó sin emitir.
 */
data class TripAis(val sent: Int, val lastSentMs: Long?, val maxHeard: Int, val silence: Silence?) {
    data class Silence(val fromMs: Long, val toMs: Long)
}

/** Null si el AIS no mandó nada, o si es una salida de antes de que se guardara. */
fun List<Sample>.ais(): TripAis? {
    if (none { it.aisHeard != null || it.aisSent != null }) return null
    val sent = filter { it.aisSent != null }
    return TripAis(
        sent = sent.size,
        lastSentMs = sent.lastOrNull()?.atMs,
        maxHeard = maxOf { it.aisHeard ?: 0 },
        silence = longestSilence().takeIf { sent.isNotEmpty() },
    )
}

/** Un hueco en la grabación no es silencio: ahí no se sabe si emitió. */
private fun List<Sample>.longestSilence(): TripAis.Silence {
    var fromMs = first().atMs
    var previousMs = fromMs
    var longest = TripAis.Silence(fromMs, fromMs)
    for (sample in this) {
        if (sample.atMs - previousMs > GAP_MS) fromMs = sample.atMs
        if (sample.atMs - fromMs > longest.toMs - longest.fromMs) longest = TripAis.Silence(fromMs, sample.atMs)
        if (sample.aisSent != null) fromMs = sample.atMs
        previousMs = sample.atMs
    }
    return longest
}
