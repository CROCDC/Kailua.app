package app.kailua.feature.trips.report

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import app.kailua.core.domain.meanAngle
import app.kailua.core.domain.normalize180
import app.kailua.core.domain.normalize360
import app.kailua.core.domain.trips.Engine
import app.kailua.core.domain.trips.EngineUse
import app.kailua.core.domain.trips.Mainsail
import app.kailua.core.domain.trips.Rig
import app.kailua.core.domain.trips.TripAnalysis
import app.kailua.core.domain.trips.averageOrNull
import app.kailua.core.ui.bearing
import app.kailua.feature.trips.hour
import app.kailua.feature.trips.pieces
import app.kailua.feature.trips.runs
import app.kailua.feature.trips.shortDay
import app.kailua.feature.trips.speeds
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * La velocidad, el viento, las velas y el motor, uno debajo del otro y con las mismas horas: mirando para abajo se ve
 * todo lo que pasaba en un momento. Las rayas paradas son los cambios, con el mismo número que en la traza.
 */
internal fun PdfPage.timeCharts(analysis: TripAnalysis, area: Rect) {
    val time = Timeline(analysis, area.left + GUTTER, area.right)
    changeNumbers(time.changes.map { Offset(it.coerceAtMost(area.right - NUMBER_RADIUS), area.top + NUMBER_RADIUS) })
    val graphs = area.height - NUMBERS_HEIGHT - 3 * TITLE_HEIGHT - 3 * ROW_HEIGHT - HOURS_HEIGHT
    var top = area.top + NUMBERS_HEIGHT
    fun box(share: Float): Rect {
        val from = top + TITLE_HEIGHT
        top = from + graphs * share
        return Rect(time.left, from, time.right, top)
    }
    speed(analysis, time, box(0.36f))
    windSpeed(analysis, time, box(0.36f))
    windDirection(analysis, time, box(0.28f))
    top += 4
    fun <T : Any> row(name: String, of: (Rig) -> T?, paint: (T) -> Paint) {
        bars(name, analysis.spans(of).map { it.painted(paint) }, time, top)
        top += ROW_HEIGHT
    }
    row("Mayor", { rig -> rig.sails.mainsail.takeIf { it != Mainsail.DOWN } }) { Paint(it.text(), it.area(), Inks.sail, Inks.sailLight) }
    row("Proa", { rig -> rig.sails.copy(mainsail = Mainsail.DOWN).takeIf { it.isUp } }) { Paint(it.label, it.headsailPercent / 100f, Inks.sail, Inks.sailLight) }
    row("Motor", { rig -> rig.engineUse.takeIf { it.engine != null } }) { Paint(it.text(), (it.powerPercent ?: 0) / 100f, Inks.soft, Inks.band) }
    for (atMs in time.hours) {
        val midnight = hour(atMs) == "00:00"
        val name = if (midnight) shortDay(atMs) else hour(atMs)
        val style = if (midnight) Styles.number else Styles.small
        val x = time.x(atMs).coerceAtMost(area.right - style.width(name) / 2)
        text(name, Offset(x, top + 9), style, Inks.soft, Align.CENTER)
    }
}

/** Dónde cae cada momento a lo ancho. */
private class Timeline(analysis: TripAnalysis, val left: Float, val right: Float) {
    private val fromMs = analysis.record.trip.startedMs
    private val lengthMs = analysis.durationMs.coerceAtLeast(1)
    val changes = analysis.stages.map { x(it.fromMs) }
    val hours = clockMarks(fromMs, fromMs + lengthMs, most = 10)

    /** Lo marcado después del último dato, con el gateway cortado, queda contra el borde y no afuera de la hoja. */
    fun x(atMs: Long): Float = (left + (atMs - fromMs).toFloat() / lengthMs * (right - left)).coerceAtMost(right)

    /** El de un pedacito de [TripAnalysis.pieces]. */
    fun x(piece: Int, count: Int): Float = left + (piece + 0.5f) / count * (right - left)
}

private fun PdfPage.speed(analysis: TripAnalysis, time: Timeline, box: Rect) {
    val speeds = analysis.speeds(PIECES)
    val scale = scaleTo(speeds.maxOfOrNull { it?.knots ?: 0.0 }?.coerceAtLeast(LOWEST_TOP_KNOTS) ?: LOWEST_TOP_KNOTS)
    frame("Velocidad, en nudos", box, scale, time, speeds.isEmpty()) { it.roundToInt().toString() }
    for (run in speeds.runs()) {
        val points = run.map { Offset(time.x(it, speeds.size), box.height(scale, speeds[it]!!.knots)) }
        if (speeds[run.first]!!.sailing) {
            area(listOf(Offset(points.first().x, box.bottom)) + points + Offset(points.last().x, box.bottom), Inks.sailLight)
            line(points, Inks.sail, CURVE_WIDTH)
        } else {
            line(points, Inks.soft, CURVE_WIDTH)
        }
    }
    key(box, listOf(Key("a vela", Inks.sail), Key("con motor o sin velas", Inks.soft)))
}

private class Winds(val lowest: Double, val average: Double, val highest: Double)

private fun PdfPage.windSpeed(analysis: TripAnalysis, time: Timeline, box: Rect) {
    val real = analysis.pieces(PIECES) { points ->
        points.mapNotNull { it.trueWind?.speedKnots }.takeIf { it.isNotEmpty() }?.let { Winds(it.min(), it.average(), it.max()) }
    }
    val apparent = analysis.pieces(PIECES) { points -> points.mapNotNull { it.sample.awsKnots }.averageOrNull() }
    val scale = scaleTo((real.mapNotNull { it?.highest } + apparent.filterNotNull()).maxOrNull()?.coerceAtLeast(LOWEST_TOP_KNOTS) ?: LOWEST_TOP_KNOTS)
    frame("Viento, en nudos", box, scale, time, real.isEmpty() && apparent.isEmpty()) { it.roundToInt().toString() }
    for (run in real.runs { _, _ -> true }) {
        fun points(of: (Winds) -> Double) = run.map { Offset(time.x(it, real.size), box.height(scale, of(real[it]!!))) }
        area(points(Winds::highest) + points(Winds::lowest).reversed(), Inks.band)
        line(points(Winds::average), Inks.ink, CURVE_WIDTH)
    }
    for (run in apparent.runs { _, _ -> true }) {
        line(run.map { Offset(time.x(it, apparent.size), box.height(scale, apparent[it]!!)) }, Inks.soft, 1.1f, gap = 2.6f)
    }
    key(box, listOf(Key("real est., y en gris cuánto variaba", Inks.ink), Key("aparente", Inks.soft, gap = 2.6f)))
}

private fun PdfPage.windDirection(analysis: TripAnalysis, time: Timeline, box: Rect) {
    val directions = analysis.pieces(PIECES) { points -> meanAngle(points.mapNotNull { it.trueWind?.directionDeg }) }
    // Alrededor de la de casi siempre: así un viento del norte no salta de 359° a 0°.
    val middle = meanAngle(directions.filterNotNull()) ?: 0.0
    val turned = directions.map { direction -> direction?.let { middle + normalize180(it - middle) } }
    val lowest = minOf(turned.minOfOrNull { it ?: middle } ?: middle, middle - LEAST_TURN_DEG)
    val highest = maxOf(turned.maxOfOrNull { it ?: middle } ?: middle, middle + LEAST_TURN_DEG)
    val step = DIRECTION_STEPS.first { (highest - lowest) / it <= 3 || it == DIRECTION_STEPS.last() }
    val scale = Scale(floor(lowest / step) * step, ceil(highest / step) * step, step)
    frame("De dónde viene el viento real est.", box, scale, time, directions.isEmpty(), ::directionText)
    for (run in turned.runs { a, b -> abs(a - b) < 180 }) {
        line(run.map { Offset(time.x(it, turned.size), box.height(scale, turned[it]!!)) }, Inks.ink, CURVE_WIDTH)
    }
}

/** `135° SE`. Las que no tienen nombre, solo el número. */
private fun directionText(degrees: Double): String {
    val whole = normalize360(degrees).roundToInt() % 360
    return listOfNotNull(bearing(degrees), POINTS[whole / 45].takeIf { whole % 45 == 0 }).joinToString(" ")
}

private fun Rect.height(scale: Scale, value: Double): Float = bottom - scale.share(value) * height

/** El título, las marcas del costado y las rayas de los cambios. */
private fun PdfPage.frame(title: String, box: Rect, scale: Scale, time: Timeline, empty: Boolean, mark: (Double) -> String) {
    text(title, Offset(box.left, box.top - 4), Styles.label, Inks.ink)
    if (empty) {
        line(box.bottomLeft, box.bottomRight, Inks.rule, 0.6f)
        text("Sin datos", box.center, Styles.small, Inks.soft, Align.CENTER)
        return
    }
    time.changes.forEach { line(Offset(it, box.top), Offset(it, box.bottom), Inks.faint, 0.6f) }
    for (value in scale.marks) {
        val y = box.height(scale, value)
        line(Offset(box.left, y), Offset(box.right, y), Inks.rule, 0.5f)
        text(mark(value), Offset(box.left - 5, y + 2.6f), Styles.small, Inks.soft, Align.RIGHT)
    }
    time.hours.forEach { line(Offset(time.x(it), box.bottom), Offset(time.x(it), box.bottom + 3), Inks.faint, 0.8f) }
}

private class Key(val name: String, val color: Color, val gap: Float? = null)

/** Qué es cada línea, a la derecha del título. */
private fun PdfPage.key(box: Rect, lines: List<Key>) {
    var right = box.right
    for (line in lines.reversed()) {
        text(line.name, Offset(right, box.top - 4), Styles.small, Inks.soft, Align.RIGHT)
        right -= Styles.small.width(line.name) + 4
        line(listOf(Offset(right - 10, box.top - 6.5f), Offset(right, box.top - 6.5f)), line.color, if (line.gap == null) 2f else 1.1f, line.gap)
        right -= 22
    }
}

/** Un rato seguido con lo mismo, aunque en el medio haya cambiado otra cosa. */
private data class Span<T>(val fromMs: Long, val toMs: Long, val what: T)

private fun <T : Any> TripAnalysis.spans(of: (Rig) -> T?): List<Span<T>> = stages.fold(mutableListOf()) { spans, stage ->
    val what = of(stage.rig)
    val last = spans.lastOrNull()
    if (last != null && last.what == what && last.toMs == stage.fromMs) {
        spans[spans.lastIndex] = last.copy(toMs = stage.toMs)
    } else if (what != null) {
        spans += Span(stage.fromMs, stage.toMs, what)
    }
    spans
}

/** @property share cuánto se llena: la vela enrollada, menos; el motor, según la potencia. */
private class Paint(val name: String, val share: Float, val color: Color, val light: Color)

private fun <T> Span<T>.painted(paint: (T) -> Paint) = Span(fromMs, toMs, paint(what))

private fun PdfPage.bars(name: String, spans: List<Span<Paint>>, time: Timeline, top: Float) {
    val bar = Rect(time.left, top + 9.5f, time.right, top + 16)
    text(name, Offset(bar.left - 5, bar.bottom - 1), Styles.label, Inks.ink, Align.RIGHT)
    line(bar.bottomLeft, bar.bottomRight, Inks.rule, 0.5f)
    spans.forEachIndexed { index, span ->
        val left = time.x(span.fromMs)
        val right = time.x(span.toMs).coerceAtLeast(left + NARROWEST_BAR)
        rect(Rect(left, bar.top, right, bar.bottom), span.what.light)
        rect(Rect(left, bar.bottom - bar.height * span.what.share, right, bar.bottom), span.what.color)
        // El nombre puede seguir en blanco hasta el próximo. Si ni así entra, está en la lista.
        val room = (spans.getOrNull(index + 1)?.let { time.x(it.fromMs) - 4 } ?: time.right) - left
        if (Styles.small.width(span.what.name) <= room) text(span.what.name, Offset(left, bar.top - 2.5f), Styles.small, Inks.ink)
    }
}

private fun Mainsail.text(): String = when {
    this == Mainsail.FULL -> "entera"
    percent != null -> "$percent %"
    else -> label
}

private fun Mainsail.area(): Float = percent?.let { it / 100f } ?: if (this == Mainsail.REEF_1) 0.7f else 0.4f

private fun EngineUse.text(): String {
    val power = powerPercent?.let { "$it %" }
    return if (engine == Engine.OUTBOARD) listOfNotNull("fuera de borda", power).joinToString(" ") else power ?: "prendido"
}

private const val PIECES = 400
private const val CURVE_WIDTH = 1.1f
private const val GUTTER = 36f
private const val NUMBERS_HEIGHT = 12f
private const val TITLE_HEIGHT = 20f
private const val ROW_HEIGHT = 19f
private const val HOURS_HEIGHT = 16f

/** Un cambio de un minuto en una salida de un día también se ve. */
private const val NARROWEST_BAR = 1.5f

/** Amarrado y en calma, que el temblor no parezca una navegada. */
private const val LOWEST_TOP_KNOTS = 3.0
private const val LEAST_TURN_DEG = 20.0
private val DIRECTION_STEPS = listOf(15.0, 30.0, 45.0, 90.0)
private val POINTS = listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")
