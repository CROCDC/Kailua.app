package app.kailua.feature.trips

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.trips.Engine
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.trips.SteadyLeg
import app.kailua.core.domain.trips.TripAis
import app.kailua.core.domain.trips.TripAnalysis
import app.kailua.core.domain.trips.TripEvent
import app.kailua.core.domain.trips.TripExport
import app.kailua.core.ui.BigButton
import app.kailua.core.ui.EstimatedMark
import app.kailua.core.ui.Figure
import app.kailua.core.ui.IconButton
import app.kailua.core.ui.KailuaIcons
import app.kailua.core.ui.NO_DATA
import app.kailua.core.ui.NumberStyle
import app.kailua.core.ui.QuietButton
import app.kailua.core.ui.SailChoice
import app.kailua.core.ui.ValueRow
import app.kailua.core.ui.decimal
import app.kailua.core.ui.duration
import app.kailua.core.ui.knots
import app.kailua.core.ui.shortDuration
import app.kailua.core.ui.sideAngle

/** @param onClose null si la lista sigue a la vista al lado: no hay adónde volver. */
@Composable
internal fun TripDetail(
    trip: OpenTrip,
    message: String?,
    headsails: List<String>,
    onCorrectSails: (Sails) -> Unit,
    onClose: (() -> Unit)?,
    onExport: (TripExport) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) = Column(
    modifier = modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
) {
    val analysis = trip.analysis
    Row(verticalAlignment = Alignment.CenterVertically) {
        onClose?.let { IconButton(KailuaIcons.Back, "Volver", onClick = it) }
        Column(Modifier.weight(1f)) {
            Text(analysis?.let { dayText(it.record.trip.startedMs) } ?: "Calculando…", style = MaterialTheme.typography.headlineSmall)
            analysis?.record?.trip?.let {
                Text(hoursText(it.startedMs, it.endedMs), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (analysis == null) return@Column
    val record = analysis.record
    if (record.trip.source != DataSource.LIVE) Text("SIMULADA: no cuenta para tu barco.", style = MaterialTheme.typography.titleSmall)
    Track(analysis)
    Summary(analysis)
    Section("Llevármela") { Exports(message, onExport) }
    if (record.trip.endedMs != null) Section("Velas") { SailCorrection(record.events, headsails, onCorrectSails) }
    if (record.events.isNotEmpty()) Section("Lo que pasó") { record.events.forEach { Happened(hour(it.atMs), it.text()) } }
    Section("AIS") { Ais(analysis.ais) }
    Section("Tramos estables") {
        if (analysis.legs.isEmpty()) {
            Text("Ninguno: hace falta un minuto a vela sin cambiar de rumbo ni de velocidad.")
        } else {
            analysis.legs.forEach { Happened(hour(it.fromMs), it.text()) }
        }
    }
    var asking by remember { mutableStateOf(false) }
    QuietButton("Borrar la salida", icon = KailuaIcons.Trash) { asking = true }
    if (asking) DeleteTripDialog(onDelete, onDismiss = { asking = false })
}

/** Para la que se navegó sin marcarlas, o con las equivocadas. */
@Composable
private fun SailCorrection(events: List<TripEvent>, headsails: List<String>, onCorrect: (Sails) -> Unit) {
    val marked = events.filterIsInstance<TripEvent.SailsChanged>()
    var chosen by remember(events) { mutableStateOf<Sails?>(null) }
    val sails = chosen
    if (sails == null) {
        Text(marked.map { it.sails.label }.distinct().joinToString(", después ").ifEmpty { "No se marcó ninguna." })
        QuietButton("Corregir las velas", icon = KailuaIcons.Pencil) { chosen = marked.lastOrNull()?.sails ?: Sails() }
        return
    }
    SailChoice(sails, headsails) { chosen = it }
    Text("Quedan para toda la salida" + if (marked.size > 1) ", en lugar de los ${marked.size} cambios marcados." else ".")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BigButton("Guardar velas", selected = true, Modifier.weight(1f)) { onCorrect(sails) }
        QuietButton("Cancelar", Modifier.weight(1f)) { chosen = null }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(title, style = MaterialTheme.typography.titleLarge)
    content()
}

@Composable
private fun Happened(hour: String, text: String) = Row(
    modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
    horizontalArrangement = Arrangement.spacedBy(14.dp),
) {
    Text(hour, style = MaterialTheme.typography.titleSmall)
    Text(text)
}

@Composable
private fun Summary(analysis: TripAnalysis) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val summary = analysis.summary
    val figures = listOfNotNull(
        Triple("Distancia", decimal(summary.miles), "mn"),
        Triple("Duración", shortDuration(analysis.durationMs), null),
        Triple("A vela", shortDuration(summary.sailingMs), null),
        Triple("A motor", shortDuration(summary.engineMs - analysis.outboardMs - analysis.sailingWithOutboardMs), null),
        Triple("Fuera de borda", shortDuration(analysis.outboardMs), null).takeIf { analysis.outboardMs > 0 },
        Triple("Vela + fuera de borda", shortDuration(analysis.sailingWithOutboardMs), null).takeIf { analysis.sailingWithOutboardMs > 0 },
        Triple("Velocidad media", summary.averageSogKnots?.let(::decimal) ?: NO_DATA, "kn"),
        Triple("Máxima en 10 s", summary.maxSogKnots?.let(::decimal) ?: NO_DATA, "kn"),
        Triple("Sin datos", shortDuration(summary.gapMs), null).takeIf { summary.gapMs > 0 },
    )
    val columns = if (maxWidth >= 560.dp) 4 else 2
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        figures.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { (label, value, unit) -> Figure(label, value, Modifier.weight(1f), unit, 36.sp) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        val (min, max) = summary.minTwsKnots to summary.maxTwsKnots
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Text(
                text = if (min != null && max != null) "${decimal(min)} a ${knots(max)}" else NO_DATA,
                style = NumberStyle,
                fontSize = 36.sp,
                maxLines = 1,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Viento real", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                EstimatedMark()
            }
        }
    }
}

/** Cómo anduvo el AIS en la salida: si escuchó, y si emitió y cada cuánto. */
@Composable
private fun Ais(ais: TripAis?) {
    if (ais == null) {
        Text("Sin datos del AIS en esta salida.")
        return
    }
    Column {
        ValueRow("Barcos a la vez", "hasta ${ais.maxHeard}")
        ValueRow("Emisiones propias", ais.sent.toString())
        ais.lastSentMs?.let { ValueRow("Última emisión", hour(it)) }
        ais.silence?.let { ValueRow("Más tiempo sin emitir", "${duration(it.toMs - it.fromMs)}, desde las ${hour(it.fromMs)}") }
    }
    if (ais.sent == 0) Text("No emitió, o el multiplexor no pasa las emisiones propias.")
}

/** La traza sola, sin carta. Llena, a vela; punteada, con motor o sin velas. Un hueco no se dibuja. */
@Composable
private fun Track(analysis: TripAnalysis) {
    val lines = remember(analysis) { analysis.track.toLines() }
    if (lines.isEmpty()) {
        Text("Sin posiciones: no hay traza.")
        return
    }
    val colors = MaterialTheme.colorScheme
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(260.dp)
            .background(colors.surfaceContainer, RoundedCornerShape(14.dp))
            .semantics { contentDescription = "Traza, el norte arriba" },
    ) {
        val margin = 18.dp.toPx()
        val place = lines.fitIn(size.width - 2 * margin, size.height - 2 * margin)
        val dots = PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 9.dp.toPx()))
        for (line in lines) {
            val path = Path().apply {
                line.points.forEachIndexed { index, point ->
                    val at = place(point).plus(margin)
                    if (index == 0) moveTo(at.x, at.y) else lineTo(at.x, at.y)
                }
            }
            if (line.sailing) {
                drawPath(path, colors.primary, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
            } else {
                drawPath(path, colors.onSurfaceVariant, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, pathEffect = dots))
            }
        }
        val start = place(lines.first().points.first()).plus(margin)
        drawCircle(colors.surface, 8.dp.toPx(), start)
        drawCircle(colors.onSurface, 8.dp.toPx(), start, style = Stroke(4.dp.toPx()))
        val north = Path().apply {
            val x = size.width - 22.dp.toPx()
            val y = 14.dp.toPx()
            moveTo(x, y)
            lineTo(x + 7.dp.toPx(), y + 20.dp.toPx())
            lineTo(x, y + 15.dp.toPx())
            lineTo(x - 7.dp.toPx(), y + 20.dp.toPx())
            close()
        }
        drawPath(north, colors.onSurface)
    }
    Text("Llena, a vela. Punteada, con motor. El círculo es donde empezó; el norte, arriba.", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}

private fun Offset.plus(margin: Float) = Offset(x + margin, y + margin)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Exports(message: String?, onExport: (TripExport) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TripExport.entries.forEach { QuietButton(it.label, icon = KailuaIcons.Share) { onExport(it) } }
    }
    message?.let { Text(it) }
}

private fun TripEvent.text(): String = when (this) {
    is TripEvent.SailsChanged -> sails.label
    is TripEvent.EngineChanged -> engine?.let { "${it.label} encendido" } ?: "Motor apagado"
    is TripEvent.Note -> "«$text»"
}

private fun SteadyLeg.text() =
    "${duration(toMs - fromMs)} · ${sails.label} · viento ${knots(twsKnots)} a ${sideAngle(twaDeg)} · ${knots(sogKnots)}"
