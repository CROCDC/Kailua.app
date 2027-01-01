package app.kailua.core.ui

import app.kailua.core.domain.normalize360
import app.kailua.core.nmea.GeoPoint
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val SPANISH = Locale.forLanguageTag("es-AR")

const val NO_DATA = "--"

fun decimal(value: Double): String = "%.1f".format(SPANISH, value).let { if (it == "-0,0") "0,0" else it }

/** La altura del agua: `2,38 m`. */
fun meters(value: Double): String = "%.2f m".format(SPANISH, value)

fun knots(value: Double): String = "${decimal(value)} kn"

/** Rumbo o dirección, siempre con tres cifras: `007°`. */
fun bearing(degrees: Double): String = "%03d°".format(normalize360(degrees).roundToInt() % 360)

/** @property label null en la proa y en la popa, que no son de ninguna banda. */
enum class Side(val label: String?) { PORT("BABOR"), STARBOARD("ESTRIBOR"), NONE(null) }

/** La banda de un ángulo de −180 a 180, ya redondeado: así coincide con el número que se ve. */
fun side(degrees: Double): Side {
    val rounded = degrees.roundToInt()
    return when {
        rounded == 0 || abs(rounded) == 180 -> Side.NONE
        rounded > 0 -> Side.STARBOARD
        else -> Side.PORT
    }
}

/** Ángulo respecto de la proa con su banda, de −180 a 180: `45° babor`. */
fun sideAngle(degrees: Double): String =
    listOfNotNull("${abs(degrees.roundToInt())}°", side(degrees).label?.lowercase()).joinToString(" ")

/** Cuánto duró o hace cuánto fue. */
fun duration(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    val minutes = seconds / 60
    return when {
        minutes >= 60 -> "${minutes / 60} h ${"%02d".format(minutes % 60)} min"
        minutes > 0 -> "$minutes min"
        else -> "$seconds s"
    }
}

/** Lo mismo, para poner en grande: `2 h 05`. */
fun shortDuration(ms: Long): String {
    val minutes = ms.coerceAtLeast(0) / 60_000
    return if (minutes >= 60) "${minutes / 60} h ${"%02d".format(minutes % 60)}" else duration(ms)
}

/** De qué día es: `hoy`, `mañana` o `01/01`. */
fun dayText(atMs: Long, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val day = Instant.ofEpochMilli(atMs).atZone(zone).toLocalDate()
    return when (ChronoUnit.DAYS.between(Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate(), day)) {
        0L -> TODAY
        1L -> "mañana"
        else -> "%02d/%02d".format(day.dayOfMonth, day.monthValue)
    }
}

const val TODAY = "hoy"

/** La hora sola, para una columna angosta: `21 h`. */
fun hourText(atMs: Long, zone: ZoneId = ZoneId.systemDefault()): String = "${Instant.ofEpochMilli(atMs).atZone(zone).hour} h"

fun coordinates(point: GeoPoint): String =
    "${coordinate(point.latitude, 'N', 'S')}  ${coordinate(point.longitude, 'E', 'O')}"

/** Grados y minutos, como en la carta. Redondea antes de separar, para no mostrar 60 minutos. */
private fun coordinate(value: Double, positive: Char, negative: Char): String {
    val thousandths = Math.round(abs(value) * 60_000)
    return "%d° %06.3f' %s".format(
        SPANISH,
        thousandths / 60_000,
        thousandths % 60_000 / 1000.0,
        if (value < 0) negative else positive,
    )
}
