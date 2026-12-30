package app.kailua.feature.river

import app.kailua.core.domain.river.RiverSource
import app.kailua.core.domain.river.TideBasis
import app.kailua.core.domain.river.TideOutlook
import app.kailua.core.domain.river.TideTrend
import app.kailua.core.domain.river.TideTurn
import app.kailua.core.domain.river.WindReading
import app.kailua.core.ui.bearing
import app.kailua.core.ui.decimal
import app.kailua.core.ui.duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val HOUR = DateTimeFormatter.ofPattern("HH:mm")

/** `23:10`, o `mañana 04:30`: a la noche, la hora sola confunde. */
internal fun clockText(atMs: Long, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val at = Instant.ofEpochMilli(atMs).atZone(zone)
    val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    return when (at.toLocalDate()) {
        today -> ""
        today.plusDays(1) -> "mañana "
        else -> "%02d/%02d ".format(at.dayOfMonth, at.monthValue)
    } + HOUR.format(at)
}

/** La hora sola, para una columna angosta: `21 h`. */
internal fun hourText(atMs: Long, zone: ZoneId = ZoneId.systemDefault()): String = "${Instant.ofEpochMilli(atMs).atZone(zone).hour} h"

/** `Sube 5 cm por hora`. */
internal fun TideOutlook.trendText(): String = when (trend) {
    TideTrend.STEADY -> "Estable"
    TideTrend.RISING -> "Sube ${(ratePerHour * 100).roundToInt()} cm por hora"
    TideTrend.FALLING -> "Baja ${(-ratePerHour * 100).roundToInt()} cm por hora"
}

internal val TideTurn.title: String get() = if (high) "Pleamar" else "Bajamar"

/** Cuánto falta y cuánto puede errar: `en 10 h 42 min · ±0,5 m`. */
internal fun TideOutlook.awayText(turn: TideTurn): String = "en ${duration(turn.atMs - nowMs)} · ±${decimal(turn.marginMeters)} m"

/** En qué se apoya lo que se ve, en un renglón. */
internal fun TideOutlook.basisText(): String {
    val measured = measured?.let { "Medido hace ${duration(nowMs - it.atMs)}." } ?: "Calculado con el Pilote Norden: acá nadie mide.".takeUnless { station.measured }
    return listOfNotNull(
        measured.takeUnless { basis == TideBasis.MOON_ONLY },
        when (basis) {
            TideBasis.FORECAST -> "Con el pronóstico del INA."
            TideBasis.MEASURED -> "No cuenta el viento que viene."
            TideBasis.MOON_ONLY -> "Sin mediciones: es solo la luna, y el viento la puede cambiar más de medio metro."
        },
    ).joinToString(" ")
}

internal fun TideOutlook.alertText(alertAtMs: Long): String {
    val limit = "${decimal(station.alertMeters!!)} m"
    return if (alertAtMs <= nowMs) "Crecida: ya pasó los $limit" else "Crecida: $limit a las ${clockText(alertAtMs, nowMs)}"
}

private val POINTS = listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")

/** De dónde viene: `del SE, 140°`. */
internal fun WindReading.fromText(): String = when (val from = fromDeg) {
    null -> if (knots < 1) "calma" else "variable"
    else -> "del ${POINTS[(from / 45).roundToInt() % 8]}, ${bearing(from)}"
}

internal fun failureText(failed: Set<RiverSource>): String =
    if (failed.size == RiverSource.entries.size) {
        "Sin internet: es lo último que se bajó."
    } else {
        "No se pudo bajar ${failed.sorted().joinToString(" ni ") { it.label }}."
    }
