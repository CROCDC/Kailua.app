package app.kailua.feature.river.widget

import app.kailua.core.domain.river.TideBasis
import app.kailua.core.domain.river.TideOutlook
import app.kailua.core.domain.river.TideTrend
import app.kailua.core.domain.river.WindReading
import app.kailua.core.ui.decimal
import app.kailua.feature.river.alertText
import app.kailua.feature.river.fromText
import app.kailua.feature.river.gustText
import app.kailua.feature.river.title
import app.kailua.feature.river.trendText
import app.kailua.feature.river.whenText
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * Lo que dice el widget: lo de arriba de cada bloque de Río, con las mismas palabras.
 *
 * @property time la hora para la que se hizo la cuenta. El widget se actualiza cada media hora, no a cada minuto: así se
 *   sabe de cuándo es lo que se ve.
 * @property notice lo que no puede pasar inadvertido: que viene una crecida, o que no hay mediciones.
 * @property level cuánta agua hay, en metros.
 * @property turn hasta dónde llega, y [turnWhen] cuándo. Si no se ve venir ninguna vuelta, qué está haciendo.
 * @property knots cuánto viento hay, o null si no hay medición de estas horas.
 * @property windFromDeg de dónde viene, para la flecha, o null si no tiene una dirección.
 */
internal data class WidgetContent(
    val place: String,
    val time: String,
    val notice: String?,
    val level: String,
    val trend: TideTrend,
    val turn: String,
    val turnWhen: String,
    val knots: String?,
    val windFromDeg: Double?,
    val windFrom: String,
    val gust: String,
) {
    /** Todo junto, para quien lo escucha en vez de verlo. */
    val spoken: String
        get() = listOfNotNull(
            "$place, $time",
            notice,
            "Agua: $level m, ${trend.spoken}",
            "$turn $turnWhen".trim(),
            if (knots == null) "Viento: $windFrom" else "Viento: $knots nudos, $windFrom",
            gust.takeIf { it.isNotEmpty() },
        ).joinToString(". ")
}

private val TideTrend.spoken: String
    get() = when (this) {
        TideTrend.RISING -> "sube"
        TideTrend.FALLING -> "baja"
        TideTrend.STEADY -> "estable"
    }

private val HOUR = DateTimeFormatter.ofPattern("HH:mm")

/** @param wind lo último medido, si es de estas horas. */
internal fun widgetContent(tide: TideOutlook, wind: WindReading?, zone: ZoneId = ZoneId.systemDefault()): WidgetContent {
    val turn = tide.turns.firstOrNull()
    return WidgetContent(
        place = tide.station.title,
        time = HOUR.format(Instant.ofEpochMilli(tide.nowMs).atZone(zone)),
        notice = tide.alertAtMs?.let { tide.alertText(it, zone) } ?: "Sin mediciones: es solo la luna".takeIf { tide.basis == TideBasis.MOON_ONLY },
        level = decimal(tide.nowMeters),
        trend = tide.trend,
        turn = turn?.let { "${it.title} ${decimal(it.meters)} m" } ?: tide.trendText(),
        turnWhen = turn?.let { whenText(it.atMs, tide.nowMs, zone) }.orEmpty(),
        knots = wind?.knots?.roundToInt()?.toString(),
        windFromDeg = wind?.fromDeg,
        windFrom = wind?.fromText() ?: "sin medición",
        gust = wind?.gustText().orEmpty(),
    )
}
