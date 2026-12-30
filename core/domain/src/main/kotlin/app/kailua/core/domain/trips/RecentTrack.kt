package app.kailua.core.domain.trips

import app.kailua.core.domain.DataSource
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lo último navegado sin una salida en curso. Cuando la app se da cuenta de que saliste ya
 * hiciste un tramo: de acá sale, para que la salida empiece en la amarra.
 */
@Singleton
class RecentTrack @Inject constructor() {
    private val samples = ArrayDeque<Pair<DataSource, Sample>>()

    @Synchronized
    fun add(source: DataSource, sample: Sample) {
        samples += source to sample
        while (sample.atMs - samples.first().second.atMs > LENGTH_MS) samples.removeFirst()
    }

    @Synchronized
    fun since(atMs: Long, source: DataSource): List<Sample> =
        samples.filter { (from, sample) -> from == source && sample.atMs >= atMs }.map { it.second }

    companion object {
        const val LENGTH_MS = 60 * 60_000L
    }
}
