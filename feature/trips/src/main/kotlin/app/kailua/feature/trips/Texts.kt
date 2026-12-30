package app.kailua.feature.trips

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val SPANISH = Locale.forLanguageTag("es-AR")
private val DAY = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", SPANISH)
private val HOUR = DateTimeFormatter.ofPattern("HH:mm", SPANISH)

private fun DateTimeFormatter.of(ms: Long) = format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

/** `Sábado 26 de diciembre`. */
internal fun dayText(ms: Long): String = DAY.of(ms).replaceFirstChar { it.uppercase(SPANISH) }

/** `13:10 a 15:40`, o `Desde las 13:10` si todavía no terminó. */
internal fun hoursText(startedMs: Long, endedMs: Long?): String =
    if (endedMs == null) "Desde las ${hour(startedMs)}" else "${hour(startedMs)} a ${hour(endedMs)}"

internal fun hour(ms: Long): String = HOUR.of(ms)
