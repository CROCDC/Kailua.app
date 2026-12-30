package app.kailua.feature.trips

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val SPANISH = Locale.forLanguageTag("es-AR")
private val START = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM, HH:mm", SPANISH)
private val HOUR = DateTimeFormatter.ofPattern("HH:mm", SPANISH)

private fun DateTimeFormatter.of(ms: Long) = format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

internal fun startText(ms: Long): String = START.of(ms).replaceFirstChar { it.uppercase(SPANISH) }

internal fun hour(ms: Long): String = HOUR.of(ms)
