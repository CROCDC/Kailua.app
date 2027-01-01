package app.kailua.core.domain.forecast

import app.kailua.core.domain.river.WindReading
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The wind one model or place gives for the crossing, hour by hour. */
data class ForecastSource(val name: String, val hours: List<WindReading>)

/** Something written down when it was reviewed: a leg with its point of sail, the way back, the sunset. */
data class ForecastNote(val title: String, val text: String)

/** @property file null until it is downloaded. */
data class ForecastImage(val id: String, val title: String, val file: File?)

/**
 * What the wind looked like for one crossing, the last time it was reviewed.
 *
 * @property day the day of departure. A crossing can last longer: the hours of each source say so.
 */
data class CrossingForecast(
    val id: String,
    val route: String,
    val day: LocalDate,
    val reviewedMs: Long,
    val sources: List<ForecastSource>,
    val notes: List<ForecastNote>,
    val images: List<ForecastImage>,
) {
    val missingImages: Int get() = images.count { it.file == null }

    private fun lastDay(zone: ZoneId): LocalDate =
        sources.flatMap { it.hours }.maxOfOrNull { Instant.ofEpochMilli(it.atMs).atZone(zone).toLocalDate() }?.coerceAtLeast(day) ?: day

    fun isOver(nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean = lastDay(zone) < Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
}

/** The next crossing first, and of each one its latest review. The ones already sailed go last. */
fun List<CrossingForecast>.nextFirst(nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): List<CrossingForecast> {
    val (over, ahead) = sortedByDescending { it.reviewedMs }.partition { it.isOver(nowMs, zone) }
    return ahead.sortedBy { it.day } + over.sortedByDescending { it.day }
}

/**
 * @property failed if the last attempt could not bring everything.
 * @property updatedMs the last time everything was brought, or null if never.
 */
data class ForecastState(
    val forecasts: List<CrossingForecast> = emptyList(),
    val refreshing: Boolean = false,
    val failed: Boolean = false,
    val updatedMs: Long? = null,
)

/** The forecasts uploaded from the computer. Once downloaded they stay on the device, and are seen without signal. */
interface ForecastRepository {
    val state: StateFlow<ForecastState>

    /** Brings what is saved, without using the internet. Only needed once: after that it does nothing. */
    suspend fun load()

    /** Returns when it is done, whether it worked or not. Does nothing without a key, or if it is already at it. */
    suspend fun refresh()
}

private const val FRESH_MS = 10 * 60_000L

suspend fun ForecastRepository.refreshIfOld(nowMs: Long) {
    val updatedMs = state.value.updatedMs
    if (updatedMs == null || nowMs - updatedMs >= FRESH_MS) refresh()
}

/**
 * The key under which the forecasts are stored. Whoever has it can read them, so it is never in the code: it is typed once.
 * It has no `i`, `l`, `o` or `u`, which are mistaken for other characters.
 */
object ForecastKey {
    const val LENGTH = 20
    private const val ALPHABET = "0123456789abcdefghjkmnpqrstvwxyz"

    /** As it was typed, with or without dashes. Null if it cannot be a key. */
    fun parse(typed: String): String? = typed.lowercase()
        .filterNot { it == '-' || it.isWhitespace() }
        .map { if (it == 'o') '0' else if (it == 'i' || it == 'l') '1' else it }
        .joinToString("")
        .takeIf { key -> key.length == LENGTH && key.all { it in ALPHABET } }
}
