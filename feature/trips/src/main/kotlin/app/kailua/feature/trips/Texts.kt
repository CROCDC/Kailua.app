package app.kailua.feature.trips

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val SPANISH = Locale.forLanguageTag("es-AR")
private val DAY = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", SPANISH)
private val YEAR = DateTimeFormatter.ofPattern(" 'de' yyyy", SPANISH)
private val SHORT_DAY = DateTimeFormatter.ofPattern("d/M", SPANISH)
private val HOUR = DateTimeFormatter.ofPattern("HH:mm", SPANISH)

private fun DateTimeFormatter.of(ms: Long) = format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

/** `Sábado 26 de diciembre`. */
internal fun dayText(ms: Long): String = DAY.of(ms).replaceFirstChar { it.uppercase(SPANISH) }

/** `Sábado 26 de diciembre de 2026`: fuera de la app hace falta el año. */
internal fun fullDayText(ms: Long): String = dayText(ms) + YEAR.of(ms)

/** `26/12`. */
internal fun shortDay(ms: Long): String = SHORT_DAY.of(ms)

/** `13:10 a 15:40`, o `Desde las 13:10` si todavía no terminó. */
internal fun hoursText(startedMs: Long, endedMs: Long?): String =
    if (endedMs == null) "Desde las ${hour(startedMs)}" else "${hour(startedMs)} a ${hour(endedMs)}"

internal fun hour(ms: Long): String = HOUR.of(ms)
