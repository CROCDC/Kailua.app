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

internal fun duration(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    val minutes = seconds / 60
    return when {
        minutes >= 60 -> "${minutes / 60} h ${"%02d".format(minutes % 60)} min"
        minutes > 0 -> "$minutes min"
        else -> "$seconds s"
    }
}
