package app.kailua.feature.trips.report

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import app.kailua.core.domain.meanAngle
import app.kailua.core.domain.trips.TripAnalysis
import app.kailua.core.nmea.GeoPoint
import app.kailua.feature.trips.fitIn
import app.kailua.feature.trips.pieces
import app.kailua.feature.trips.toLines
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * La traza, con el norte arriba. Llena, a vela; de puntos, con motor. Encima, el número de cada cambio de
 * [TripAnalysis.stages] y, cada tanto, hacia dónde iba el viento y con cuántos nudos.
 */
internal fun PdfPage.map(analysis: TripAnalysis, area: Rect) {
    rect(area, Inks.panel)
    val lines = analysis.track.toLines()
    if (lines.isEmpty()) {
        text("Sin posiciones: no hay traza.", area.center, Styles.body, Inks.soft, Align.CENTER)
        return
    }
    val inner = area.deflate(MARGIN)
    val fit = lines.fitIn(inner.width, inner.height)
    fun place(point: GeoPoint) = inner.topLeft + fit(point)

    val drawn = lines.map { it.points.map(::place) }
    lines.forEachIndexed { index, line ->
        if (line.sailing) line(drawn[index], Inks.sail, TRACK_WIDTH) else line(drawn[index], Inks.soft, TRACK_WIDTH, gap = 5f)
    }
    val changes = analysis.stages.mapNotNull { stage -> analysis.positionFrom(stage.fromMs)?.let(::place) }
    wind(analysis, ::place, drawn.flatten(), changes)
    circle(drawn.last().last(), 3.5f, Inks.ink)
    changeNumbers(changes)
    north(Offset(area.right - 16, area.top + 24))
    val mile = lines.first().points.first().let { (place(it) - place(it.copy(latitude = it.latitude + 1.0 / 60))).y }
    milesBar(Offset(area.left + 12, area.bottom - 10), mile, area.width / 4)
}

private fun TripAnalysis.positionFrom(atMs: Long): GeoPoint? =
    (track.firstOrNull { it.sample.atMs >= atMs && it.sample.position != null } ?: track.lastOrNull { it.sample.position != null })?.sample?.position

/** @property directionDeg de dónde viene. */
private data class WindAt(val position: GeoPoint, val knots: Double, val directionDeg: Double)

/** Va hacia [ahead], que mide uno, y termina en [tip]. El número va atrás. */
private class Arrow(val tip: Offset, val ahead: Offset) {
    val tail = tip - ahead * 15f
    val middle = tip - ahead * 7.5f
    val number = tail - ahead * 6f

    /** Que se lea: ni encima de la traza ni de los números de los cambios. */
    fun isClear(track: List<Offset>, changes: List<Offset>): Boolean =
        track.none { it.isNear(number, 7f) || it.isNear(middle, 4f) } &&
            changes.none { it.isNear(number, NUMBER_RADIUS * 2) || it.isNear(middle, NUMBER_RADIUS * 2) || it.isNear(tip, NUMBER_RADIUS * 1.5f) }
}

private fun Offset.isNear(other: Offset, distance: Float) = (this - other).getDistanceSquared() < distance * distance

private fun PdfPage.wind(analysis: TripAnalysis, place: (GeoPoint) -> Offset, track: List<Offset>, changes: List<Offset>) {
    val winds = analysis.pieces(MOST_WINDS) { points ->
        val known = points.filter { it.sample.position != null && it.trueWind?.directionDeg != null }
        val direction = meanAngle(known.map { it.trueWind!!.directionDeg!! }) ?: return@pieces null
        WindAt(known[known.size / 2].sample.position!!, known.map { it.trueWind!!.speedKnots }.average(), direction)
    }
    val drawn = mutableListOf<Offset>()
    for (wind in winds.filterNotNull()) {
        val at = place(wind.position)
        if (drawn.any { it.isNear(at, ARROWS_APART) }) continue
        val goesTo = Math.toRadians(wind.directionDeg + 180)
        val ahead = Offset(sin(goesTo).toFloat(), -cos(goesTo).toFloat())
        val across = Offset(-ahead.y, ahead.x)
        // Con el viento a lo largo de la traza, la flecha va al costado.
        val arrow = listOf(0f, ASIDE, -ASIDE).map { Arrow(at - ahead * 5f + across * it, ahead) }.firstOrNull { it.isClear(track, changes) } ?: continue
        drawn += at
        line(arrow.tail, arrow.tip, Inks.ink, 1f)
        area(listOf(arrow.tip, arrow.tip - ahead * 5.5f + across * 2.6f, arrow.tip - ahead * 5.5f - across * 2.6f), Inks.ink)
        text(wind.knots.roundToInt().toString(), arrow.number + Offset(0f, 2.5f), Styles.small, Inks.ink, Align.CENTER)
    }
}

/** Los que se pisarían no llevan el suyo: siguen en la lista, en orden. */
internal fun PdfPage.changeNumbers(places: List<Offset>) {
    val drawn = mutableListOf<Offset>()
    places.forEachIndexed { index, at ->
        if (drawn.any { it.isNear(at, NUMBER_RADIUS * 2) }) return@forEachIndexed
        drawn += at
        circle(at, NUMBER_RADIUS, Inks.paper, border = Inks.ink, width = 1.2f)
        text("${index + 1}", at + Offset(0f, 2.6f), Styles.number, Inks.ink, Align.CENTER)
    }
}

private fun PdfPage.north(at: Offset) {
    area(listOf(at + Offset(0f, -12f), at + Offset(5f, 2f), at + Offset(0f, -1.5f), at + Offset(-5f, 2f)), Inks.ink)
    text("N", at + Offset(0f, 11f), Styles.number, Inks.ink, Align.CENTER)
}

/** @param mile cuánto mide una milla en la hoja. */
private fun PdfPage.milesBar(at: Offset, mile: Float, most: Float) {
    val miles = BAR_MILES.last { it * mile <= most || it == BAR_MILES.first() }
    val end = at + Offset((miles * mile).toFloat(), 0f)
    line(listOf(at - Offset(0f, 4f), at, end, end - Offset(0f, 4f)), Inks.ink, 1f)
    text("${miles.toString().removeSuffix(".0").replace('.', ',')} mn", end + Offset(5f, 0f), Styles.small, Inks.ink)
}

internal const val NUMBER_RADIUS = 6f

/** Lugar para que una flecha del borde entre entera. */
private const val MARGIN = 30f
private const val TRACK_WIDTH = 2f
private const val ARROWS_APART = 44f
private const val ASIDE = 11f
private const val MOST_WINDS = 120
private val BAR_MILES = listOf(0.05, 0.1, 0.2, 0.5, 1.0, 2.0, 5.0, 10.0, 20.0, 50.0, 100.0)
