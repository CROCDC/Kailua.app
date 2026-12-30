package app.kailua.feature.trips

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.trips.SteadyLeg
import app.kailua.core.domain.trips.TripAis
import app.kailua.core.domain.trips.TripAnalysis
import app.kailua.core.domain.trips.TripEvent
import app.kailua.core.domain.trips.TripExport
import app.kailua.core.ui.NO_DATA
import app.kailua.core.ui.SailChoice
import app.kailua.core.ui.decimal
import app.kailua.core.ui.duration
import app.kailua.core.ui.knots
import app.kailua.core.ui.sideAngle
import app.kailua.core.ui.stale

@Composable
internal fun TripDetail(
    trip: OpenTrip,
    message: String?,
    headsails: List<String>,
    onCorrectSails: (Sails) -> Unit,
    onClose: () -> Unit,
    onExport: (TripExport) -> Unit,
    onDelete: () -> Unit,
) = Column(
    modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    OutlinedButton(onClick = onClose) { Text("Volver") }
    val analysis = trip.analysis
    if (analysis == null) {
        Text("Calculando…")
        return@Column
    }
    val record = analysis.record
    Text(startText(record.trip.startedMs), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
    if (record.trip.source != DataSource.LIVE) Text("SIMULADA: no cuenta para tu barco.", fontWeight = FontWeight.Bold)
    Track(analysis)
    Summary(analysis)
    Section("Llevármela") { Exports(message, onExport) }
    if (record.trip.endedMs != null) Section("Velas") { SailCorrection(record.events, headsails, onCorrectSails) }
    if (record.events.isNotEmpty()) Section("Lo que pasó") { record.events.forEach { Text("${hour(it.atMs)}  ${it.text()}") } }
    Section("AIS") { Ais(analysis.ais) }
    Section("Tramos estables") {
        if (analysis.legs.isEmpty()) {
            Text("Ninguno: hace falta un minuto a vela sin cambiar de rumbo ni de velocidad.")
        } else {
            analysis.legs.forEach { Text(it.text()) }
        }
    }
    var asking by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { asking = true }) { Text("Borrar la salida") }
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
        OutlinedButton(onClick = { chosen = marked.lastOrNull()?.sails ?: Sails() }) { Text("Corregir las velas") }
        return
    }
    SailChoice(sails, headsails) { chosen = it }
    Text("Quedan para toda la salida" + if (marked.size > 1) ", en lugar de los ${marked.size} cambios marcados." else ".")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { onCorrect(sails) }) { Text("Guardar velas") }
        OutlinedButton(onClick = { chosen = null }) { Text("Cancelar") }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    HorizontalDivider()
    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    content()
}

@Composable
private fun Summary(analysis: TripAnalysis) = Column {
    val summary = analysis.summary
    Line("Distancia", "${decimal(summary.miles)} mn")
    Line("Duración", duration(analysis.durationMs))
    Line("A vela", duration(summary.sailingMs))
    Line("A motor", duration(summary.engineMs))
    if (summary.gapMs > 0) Line("Sin datos", duration(summary.gapMs))
    Line("Velocidad media", summary.averageSogKnots?.let(::knots) ?: NO_DATA)
    Line("Máxima en 10 s", summary.maxSogKnots?.let(::knots) ?: NO_DATA)
    val (min, max) = summary.minTwsKnots to summary.maxTwsKnots
    Line("Viento real (est.)", if (min != null && max != null) "${decimal(min)} a ${knots(max)}" else NO_DATA)
}

@Composable
private fun Ais(ais: TripAis?) {
    if (ais == null) {
        Text("Sin datos del AIS en esta salida.")
        return
    }
    Line("Barcos a la vez", "hasta ${ais.maxHeard}")
    Line("Emisiones propias", ais.sent.toString())
    ais.lastSentMs?.let { Line("Última emisión", hour(it)) }
    ais.silence?.let { Line("Más tiempo sin emitir", "${duration(it.toMs - it.fromMs)}, desde las ${hour(it.fromMs)}") }
    if (ais.sent == 0) Text("No emitió, o el multiplexor no pasa las emisiones propias.")
}

@Composable
private fun Line(label: String, value: String) =
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.titleMedium)
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }

/** La traza sola, sin carta. Llena, a vela; atenuada, a motor o sin velas. Un hueco no se dibuja. */
@Composable
private fun Track(analysis: TripAnalysis) {
    val lines = remember(analysis) { analysis.track.toLines() }
    if (lines.isEmpty()) {
        Text("Sin posiciones: no hay traza.")
        return
    }
    val sailing = MaterialTheme.colorScheme.onSurface
    val other = MaterialTheme.colorScheme.stale
    Canvas(Modifier.fillMaxWidth().height(280.dp).semantics { contentDescription = "Traza, el norte arriba" }) {
        val margin = 8.dp.toPx()
        val place = lines.fitIn(size.width - 2 * margin, size.height - 2 * margin)
        for (line in lines) {
            val color = if (line.sailing) sailing else other
            line.points.zipWithNext { from, to ->
                drawLine(color, place(from).plus(margin), place(to).plus(margin), 3.dp.toPx(), StrokeCap.Round)
            }
        }
        drawCircle(sailing, 6.dp.toPx(), place(lines.first().points.first()).plus(margin))
    }
    Text("El punto es donde empezó. Más clara, a motor.")
}

private fun Offset.plus(margin: Float) = Offset(x + margin, y + margin)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Exports(message: String?, onExport: (TripExport) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TripExport.entries.forEach { Button(onClick = { onExport(it) }) { Text(it.label) } }
    }
    message?.let { Text(it) }
}

@Composable
internal fun DeleteTripDialog(onDelete: () -> Unit, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("¿Borrar esta salida?") },
    text = { Text("No se puede recuperar.") },
    confirmButton = {
        TextButton(
            onClick = {
                onDismiss()
                onDelete()
            },
        ) { Text("Borrarla") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
)

private fun TripEvent.text(): String = when (this) {
    is TripEvent.SailsChanged -> sails.label
    is TripEvent.EngineChanged -> if (on) "Motor encendido" else "Motor apagado"
    is TripEvent.Note -> "«$text»"
}

private fun SteadyLeg.text() =
    "${hour(fromMs)}  ${duration(toMs - fromMs)} · ${sails.label} · viento ${knots(twsKnots)} a ${sideAngle(twaDeg)} · ${knots(sogKnots)}"
