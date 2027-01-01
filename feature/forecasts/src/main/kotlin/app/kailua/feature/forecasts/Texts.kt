package app.kailua.feature.forecasts

import app.kailua.core.domain.forecast.CrossingForecast
import app.kailua.core.domain.forecast.ForecastSource
import app.kailua.core.domain.river.WindReading
import app.kailua.core.ui.TODAY
import app.kailua.core.ui.dayText
import app.kailua.core.ui.duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val SPANISH = Locale.forLanguageTag("es-AR")
private val DAY = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", SPANISH)
private val HOUR = DateTimeFormatter.ofPattern("HH:mm")

/** `Domingo 3 de enero`. */
internal fun fullDay(day: LocalDate): String = DAY.format(day).replaceFirstChar { it.uppercase(SPANISH) }

/** `Revisado hoy 12:30, hace 2 h 10 min`: an old forecast has to look old. */
internal fun CrossingForecast.reviewedText(nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val day = when (val day = dayText(reviewedMs, nowMs, zone)) {
        TODAY -> day
        dayText(nowMs - DAY_MS, nowMs, zone) -> "ayer"
        else -> "el $day"
    }
    val ago = nowMs - reviewedMs
    val howLong = if (ago < 2 * DAY_MS) duration(ago) else "${ago / DAY_MS} días"
    return "Revisado $day ${HOUR.format(Instant.ofEpochMilli(reviewedMs).atZone(zone))}, hace $howLong"
}

/** Whether what is on screen will still be there without signal. */
internal fun CrossingForecast.savedText(): String = when (missingImages) {
    0 -> "Guardado en el equipo: se ve sin señal."
    1 -> "Falta bajar una captura."
    else -> "Faltan bajar $missingImages capturas."
}

/** One column every three hours, the same ones for every source, so that one can be compared with the other. */
internal fun ForecastSource.columns(zone: ZoneId = ZoneId.systemDefault()): List<WindReading> =
    hours.filter { Instant.ofEpochMilli(it.atMs).atZone(zone).hour % STEP_HOURS == 0 }.ifEmpty { hours }

/** The column in progress: the last one that has started, if it is not over. */
internal fun List<WindReading>.current(nowMs: Long): WindReading? =
    lastOrNull { it.atMs <= nowMs }?.takeIf { nowMs - it.atMs < STEP_HOURS * HOUR_MS }

private const val STEP_HOURS = 3
private const val HOUR_MS = 3_600_000L
private const val DAY_MS = 24 * HOUR_MS
