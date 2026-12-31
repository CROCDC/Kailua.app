package app.kailua.feature.logs

import app.kailua.core.domain.logs.LogFile
import app.kailua.core.domain.logs.LogRecording
import app.kailua.core.ui.duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val SPANISH = Locale.forLanguageTag("es-AR")
private val DAY = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", SPANISH)
private val HOUR = DateTimeFormatter.ofPattern("HH:mm", SPANISH)

/**
 * Cuándo empezó, que es lo primero que se busca: `Grabando desde las 14:32` o
 * `Sábado 26 de diciembre, 14:32`. De uno importado no se sabe, y va el nombre.
 */
internal fun LogRecording.title(isRecording: Boolean): String {
    val started = started ?: return files.first().name
    return if (isRecording) "Grabando desde las ${HOUR.format(started)}" else "${day(started)}, ${HOUR.format(started)}"
}

/**
 * Hasta cuándo y cuánto duró: `Hasta las 16:10 · 1 h 38 min`. De la que se está grabando, el día.
 * Null si no se sabe cuándo empezó.
 */
internal fun LogRecording.span(isRecording: Boolean, zone: ZoneId = ZoneId.systemDefault()): String? {
    val started = started ?: return null
    if (isRecording) return day(started)
    val ended = Instant.ofEpochMilli(endedMs).atZone(zone)
    return "Hasta las ${HOUR.format(ended)} · ${duration(endedMs - started.atZone(zone).toInstant().toEpochMilli())}"
}

/**
 * Lo que trae: `2,1 MB · NMEA y planilla`.
 *
 * @param size lo que ocupa, ya escrito.
 */
internal fun LogRecording.contents(size: String): String = when {
    started == null -> size
    files.size > 1 -> "$size · NMEA y planilla"
    nmea != null -> "$size · solo el NMEA"
    else -> "$size · solo la planilla"
}

/** Los nombres de los archivos, como quedan en Descargas. */
internal fun List<LogFile>.names(): String = joinToString(" y ") { it.name }

private fun day(time: LocalDateTime): String = DAY.format(time).replaceFirstChar { it.uppercase(SPANISH) }
