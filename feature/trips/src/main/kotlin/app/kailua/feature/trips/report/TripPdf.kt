package app.kailua.feature.trips.report

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.trips.TripAnalysis
import app.kailua.core.domain.trips.TripEvent
import app.kailua.core.domain.trips.TripReport
import app.kailua.core.domain.trips.TripStage
import app.kailua.core.ui.NO_DATA
import app.kailua.core.ui.bearing
import app.kailua.core.ui.coordinates
import app.kailua.core.ui.decimal
import app.kailua.core.ui.duration
import app.kailua.core.ui.knots
import app.kailua.core.ui.sideAngle
import app.kailua.feature.trips.figures
import app.kailua.feature.trips.fullDayText
import app.kailua.feature.trips.hour
import app.kailua.feature.trips.hoursText
import app.kailua.feature.trips.shortDay
import app.kailua.feature.trips.title
import app.kailua.feature.trips.windText
import java.io.OutputStream
import javax.inject.Inject

/**
 * La salida entera en un PDF. En la primera hoja, todo dibujado: la traza, y con las mismas horas la velocidad, el
 * viento, las velas y el motor. Después, lo mismo escrito: cada cambio, las notas, y los instrumentos cada tanto.
 */
internal class TripPdf @Inject constructor() : TripReport {
    override fun write(analysis: TripAnalysis, out: OutputStream) = analysis.toPdf().write(out)
}

internal fun TripAnalysis.toPdf(): Pdf {
    val trip = record.trip
    val days = Days(shortDay(trip.startedMs) != shortDay(endMs))
    val pdf = Pdf("Salida del ${fullDayText(trip.startedMs).replaceFirstChar(Char::lowercase)}")
    pdf.page().apply {
        text(fullDayText(trip.startedMs), Offset(LEFT, 52f), Styles.title, Inks.ink)
        val hours = if (trip.endedMs != null && days.several) "${days.moment(trip.startedMs)} a ${days.moment(endMs)}" else hoursText(trip.startedMs, trip.endedMs)
        text(hours, Offset(RIGHT, 52f), Styles.body, Inks.soft, Align.RIGHT)
        var y = 84f
        if (trip.source != DataSource.LIVE) text("SIMULADA", Offset(RIGHT, 38f), Styles.section, Inks.ink, Align.RIGHT)
        val figures = figures().map { it.label to if (it.value == NO_DATA) NO_DATA else listOfNotNull(it.value, it.unit).joinToString(" ") }
        for (row in (figures + ("Viento real est." to summary.windText())).chunked(FIGURES_PER_ROW)) {
            row.forEachIndexed { index, (label, value) ->
                val x = LEFT + index * (RIGHT - LEFT) / FIGURES_PER_ROW
                text(value, Offset(x, y), Styles.figure, Inks.ink)
                text(label, Offset(x, y + 11), Styles.small, Inks.soft)
            }
            y += 32
        }
        val map = Rect(LEFT, y - 8, RIGHT, MAP_BOTTOM)
        map(this@toPdf, map)
        text("Línea llena, a vela; de puntos, con motor o sin velas. Los números son los cambios de velas o de motor, los mismos de abajo y de la lista.", Offset(LEFT, map.bottom + 11), Styles.small, Inks.soft)
        text("El punto negro es hasta dónde llegó. Las flechas van hacia donde iba el viento real est., con sus nudos.", Offset(LEFT, map.bottom + 20), Styles.small, Inks.soft)
        timeCharts(this@toPdf, Rect(LEFT, map.bottom + 30, RIGHT, BOTTOM))
    }
    Table(pdf).apply {
        whatHappened(this@toPdf, days)
        instruments(this@toPdf, days)
        steadyLegs(this@toPdf, days)
    }
    pdf.pages.forEachIndexed { index, page ->
        page.text(if (trip.source == DataSource.LIVE) "Kailua" else "Kailua, SIMULADA", Offset(LEFT, FOOTER), Styles.small, Inks.ink)
        page.text("est.: estimado con la velocidad y el rumbo del GPS, sin corredera ni compás", Offset((LEFT + RIGHT) / 2, FOOTER), Styles.small, Inks.soft, Align.CENTER)
        page.text("${index + 1} de ${pdf.pages.size}", Offset(RIGHT, FOOTER), Styles.small, Inks.ink, Align.RIGHT)
    }
    return pdf
}

/** Las horas solas alcanzan si es todo en un día. */
private class Days(val several: Boolean) {
    fun moment(atMs: Long): String = if (several) "${shortDay(atMs)} ${hour(atMs)}" else hour(atMs)
}

/** @property x donde empieza, o donde termina si va contra la derecha. */
private class Column(val title: String, val x: Float, val align: Align = Align.LEFT, val width: Float = Float.MAX_VALUE)

private class Table(private val pdf: Pdf) {
    private var page = pdf.page()
    private var y = TOP
    private var columns = emptyList<Column>()

    fun start(title: String, columns: List<Column>) {
        // Un título no queda solo al pie de la hoja.
        if (y + 60 > BOTTOM) next()
        if (y > TOP) y += 22
        page.text(title, Offset(LEFT, y + 10), Styles.section, Inks.ink)
        y += 26
        this.columns = columns
        heading()
    }

    fun row(cells: List<String>, style: Style = Styles.small) {
        val lines = cells.mapIndexed { index, cell -> style.wrap(cell, columns[index].width) }
        val height = lines.maxOf { it.size } * LINE_HEIGHT + 3
        if (y + height > BOTTOM) {
            next()
            heading()
        }
        lines.forEachIndexed { index, cell ->
            cell.forEachIndexed { line, text -> page.text(text, Offset(columns[index].x, y + 8 + line * LINE_HEIGHT), style, Inks.ink, columns[index].align) }
        }
        y += height
        page.line(Offset(LEFT, y), Offset(RIGHT, y), Inks.rule, 0.4f)
    }

    fun text(text: String) {
        page.text(text, Offset(LEFT, y + 8), Styles.small, Inks.soft)
        y += LINE_HEIGHT + 3
    }

    private fun heading() {
        columns.forEach { page.text(it.title, Offset(it.x, y), Styles.number, Inks.soft, it.align) }
        y += 4
        page.line(Offset(LEFT, y), Offset(RIGHT, y), Inks.soft, 0.8f)
    }

    private fun next() {
        page = pdf.page()
        y = TOP
    }
}

private fun Table.whatHappened(analysis: TripAnalysis, days: Days) {
    start(
        "Lo que pasó",
        listOf(
            Column("N.º", LEFT), Column("Hora", 58f), Column("Velas y motor, o nota", 112f, width = 205f), Column("Duró", 368f, Align.RIGHT),
            Column("Distancia", 416f, Align.RIGHT), Column("Velocidad", 464f, Align.RIGHT), Column("Viento real est.", RIGHT, Align.RIGHT),
        ),
    )
    val stages = analysis.stages.mapIndexed { index, stage -> stage.fromMs to stage.cells(index + 1, days) }
    val notes = analysis.record.events.filterIsInstance<TripEvent.Note>().map { it.atMs to listOf("", days.moment(it.atMs), "«${it.text}»") }
    (stages + notes).sortedBy { it.first }.forEach { (_, cells) -> row(cells) }
}

private fun TripStage.cells(number: Int, days: Days) = listOf(
    "$number", days.moment(fromMs), rig.title(), duration(toMs - fromMs), "${decimal(miles)} mn", averageSogKnots?.let(::knots).orEmpty(),
    windText(averageTwsKnots, windDirectionDeg),
)

/** Lo que sirve para comparar: ver [app.kailua.core.domain.trips.SteadyLeg]. */
private fun Table.steadyLegs(analysis: TripAnalysis, days: Days) {
    if (analysis.legs.isEmpty()) return
    start(
        "Tramos estables, a vela",
        listOf(
            Column("Hora", LEFT), Column("Velas", 112f, width = 180f), Column("Duró", 340f, Align.RIGHT),
            Column("Viento real est.", 424f, Align.RIGHT), Column("Velocidad", 484f, Align.RIGHT), Column("VMG est.", RIGHT, Align.RIGHT),
        ),
    )
    for (leg in analysis.legs) {
        val wind = "${knots(leg.twsKnots)} a ${sideAngle(leg.twaDeg)}"
        row(listOf(days.moment(leg.fromMs), leg.sails.label, duration(leg.toMs - leg.fromMs), wind, knots(leg.sogKnots), knots(leg.vmgKnots)))
    }
}

private fun Table.instruments(analysis: TripAnalysis, days: Days) {
    val moments = clockMarks(analysis.record.trip.startedMs, analysis.endMs, MOST_MOMENTS)
    val known = moments.associateWith(analysis::at)
    val every = if (moments.size > 1) ", cada ${duration(moments[1] - moments[0])}" else ""
    start(
        "Los instrumentos$every",
        listOf(
            Column("Hora", LEFT), Column("Posición", 84f), Column("Velocidad", 242f, Align.RIGHT), Column("Rumbo", 276f, Align.RIGHT),
            Column("Viento aparente", 290f), Column("Viento real est.", 372f), Column("Velas y motor", 484f, width = RIGHT - 484f),
        ),
    )
    if (known.values.all { it == null }) return text("Sin datos.")
    for ((atMs, point) in known) {
        if (point == null) {
            row(listOf(days.moment(atMs), "Sin datos"))
            continue
        }
        val apparent = listOfNotNull(point.sample.awsKnots?.let(::knots), analysis.awaDeg(point)?.let(::sideAngle)).joinToString(", ")
        val wind = point.trueWind
        val real = listOf(windText(wind?.speedKnots, wind?.directionDeg), wind?.angleDeg?.let(::sideAngle).orEmpty()).filter(String::isNotEmpty).joinToString(", ")
        row(
            listOf(
                days.moment(atMs), point.sample.position?.let(::coordinates).orEmpty(), point.sogKnots?.let(::knots).orEmpty(),
                point.sample.cogDeg?.let(::bearing).orEmpty(), apparent, real, point.rig.title(),
            ),
        )
    }
}

/** `9,2 kn de 135°`. */
private fun windText(speedKnots: Double?, directionDeg: Double?): String =
    speedKnots?.let { listOfNotNull(knots(it), directionDeg?.let { from -> "de ${bearing(from)}" }).joinToString(" ") }.orEmpty()

private const val LEFT = 36f
private const val RIGHT = 559f
private const val TOP = 36f
private const val BOTTOM = 800f
private const val FOOTER = 821f
private const val MAP_BOTTOM = 420f
private const val FIGURES_PER_ROW = 4
private const val LINE_HEIGHT = 9f
private const val MOST_MOMENTS = 100
