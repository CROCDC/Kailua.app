package app.kailua.feature.trips

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.trips.CurrentTrip
import app.kailua.core.domain.trips.GAP_MS
import app.kailua.core.domain.trips.Mainsail
import app.kailua.core.domain.trips.Rig
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.trips.TripAdvice
import app.kailua.core.domain.trips.TripSummary
import app.kailua.core.ui.decimal

data class TripsActions(
    val start: () -> Unit = {},
    val finish: () -> Unit = {},
    val resumeLast: () -> Unit = {},
    val setSails: (Sails) -> Unit = {},
    val setEngine: (Boolean) -> Unit = {},
    val addNote: (String) -> Unit = {},
    val accept: (TripAdvice) -> Unit = {},
    val reject: (TripAdvice) -> Unit = {},
    val open: (tripId: Long) -> Unit = {},
    val exportGpx: (tripId: Long) -> Unit = {},
    val delete: (tripId: Long) -> Unit = {},
)

/** Mientras se puede haber terminado sin querer. */
private const val RESUMABLE_MS = 30 * 60_000L

@Composable
fun TripsScreen(
    state: TripsState,
    advice: TripAdvice?,
    actions: TripsActions,
    exporting: TripExporting? = null,
) = LazyColumn(
    modifier = Modifier.padding(horizontal = 16.dp).testTag("salidas"),
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    advice?.let { item { Advice(it, actions) } }
    val current = state.current
    if (current == null) {
        item { BigButton("Empezar salida", selected = true, Modifier.fillMaxWidth(), actions.start) }
        val lastEndedMs = state.finished.maxOfOrNull { it.trip.endedMs ?: 0 }
        if (lastEndedMs != null && state.nowMs - lastEndedMs < RESUMABLE_MS) {
            item { OutlinedButton(onClick = actions.resumeLast) { Text("Seguir la que terminó recién") } }
        }
        if (state.finished.isEmpty()) item { Text("Acá quedan tus salidas: la traza, las velas, el viento y los tiempos.") }
    } else {
        item { CurrentTripControls(current, state, actions, exporting) }
    }
    items(state.finished, key = { it.trip.id }) { TripCard(it, actions, exporting) }
}

@Composable
private fun Advice(advice: TripAdvice, actions: TripsActions) = Column(
    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Text(advice.question, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BigButton(advice.accept, selected = true, Modifier.weight(1f)) { actions.accept(advice) }
        BigButton(advice.reject, selected = false, Modifier.weight(1f)) { actions.reject(advice) }
    }
}

@Composable
private fun CurrentTripControls(current: CurrentTrip, state: TripsState, actions: TripsActions, exporting: TripExporting?) =
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val rig = current.rig
        val lastMs = current.last?.atMs ?: current.trip.startedMs
        val nowMs = maxOf(state.nowMs, lastMs)
        if (current.trip.source != DataSource.LIVE) Text("Salida simulada: no cuenta para tu barco.", fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Figure("Duración", duration(nowMs - current.trip.startedMs), Modifier.weight(1f))
            Figure("Distancia", "${decimal(current.miles)} mn", Modifier.weight(1f))
        }
        if (nowMs - lastMs > GAP_MS) {
            Text(
                "Sin grabar desde hace ${duration(nowMs - lastMs)}: no llegan datos. Queda marcado como hueco.",
                color = MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.Bold,
            )
        }
        EngineChoice(rig, actions.setEngine)
        SailChoice(rig.sails, state.headsails, actions.setSails)
        NoteEditor(actions.addNote)
        FinishButton(actions.finish)
        TripButtons(current.trip.id, actions, exporting)
        HorizontalDivider()
    }

@Composable
private fun Figure(label: String, value: String, modifier: Modifier) = Column(modifier.semantics(mergeDescendants = true) {}) {
    Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Text(
        text = value,
        style = MaterialTheme.typography.displaySmall,
        autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = 40.sp, stepSize = 1.sp),
        fontWeight = FontWeight.Black,
        maxLines = 1,
    )
}

@Composable
private fun EngineChoice(rig: Rig, onChange: (Boolean) -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    BigButton("A motor", selected = rig.engineOn, Modifier.weight(1f)) { if (!rig.engineOn) onChange(true) }
    BigButton("Sin motor", selected = !rig.engineOn, Modifier.weight(1f)) { if (rig.engineOn) onChange(false) }
}

/** Un toque por cambio: nada de desplegar listas timoneando. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SailChoice(sails: Sails, headsails: List<String>, onChange: (Sails) -> Unit) {
    fun change(next: Sails) { if (next != sails) onChange(next) }
    Choices {
        Mainsail.entries.forEach { mainsail ->
            BigButton(mainsail.label, selected = mainsail == sails.mainsail) { change(sails.copy(mainsail = mainsail)) }
        }
    }
    Choices {
        BigButton("Sin proa", selected = sails.headsail == null) { change(sails.copy(headsail = null)) }
        // Si se la sacó de la lista navegando con ella, se sigue viendo.
        (headsails + listOfNotNull(sails.headsail)).distinct().forEach { headsail ->
            BigButton(headsail, selected = headsail == sails.headsail) { change(sails.copy(headsail = headsail)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(content: @Composable () -> Unit) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) { content() }

/** Para tocar con el barco moviéndose. */
@Composable
internal fun BigButton(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val size = modifier.heightIn(min = 60.dp).semantics { this.selected = selected }
    val label: @Composable () -> Unit = { Text(text, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
    if (selected) Button(onClick, size) { label() } else OutlinedButton(onClick, size) { label() }
}

/** Se escribe ahí mismo, sin tapar lo demás. */
@Composable
private fun NoteEditor(onNote: (String) -> Unit) {
    var note by rememberSaveable { mutableStateOf<String?>(null) }
    val text = note
    if (text == null) {
        BigButton("Anotar algo", selected = false, Modifier.fillMaxWidth()) { note = "" }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(text, { note = it }, Modifier.fillMaxWidth(), label = { Text("Nota") })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = text.isNotBlank(),
                onClick = {
                    note = null
                    onNote(text.trim())
                },
            ) { Text("Guardar") }
            OutlinedButton(onClick = { note = null }) { Text("Cancelar") }
        }
    }
}

/** Sin preguntar: si fue sin querer, se puede seguir. */
@Composable
private fun FinishButton(onFinish: () -> Unit) =
    BigButton("Terminar salida", selected = false, Modifier.fillMaxWidth(), onFinish)

@Composable
private fun TripCard(summary: TripSummary, actions: TripsActions, exporting: TripExporting?) = OutlinedCard(
    onClick = { actions.open(summary.trip.id) },
    modifier = Modifier.fillMaxWidth(),
    border = BorderStroke(2.dp, MaterialTheme.colorScheme.outline),
) {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(startText(summary.trip.startedMs), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(listOfNotNull(
            "${decimal(summary.miles)} mn",
            duration(summary.durationMs),
            "a vela ${duration(summary.sailingMs)}".takeIf { summary.sailingMs > 0 },
            "SIMULADA".takeIf { summary.trip.source != DataSource.LIVE },
        ).joinToString(" · "))
        TripButtons(summary.trip.id, actions, exporting)
    }
}

/** Lo que se puede hacer con una salida, en curso o terminada. */
@Composable
private fun TripButtons(tripId: Long, actions: TripsActions, exporting: TripExporting?) =
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        var asking by remember { mutableStateOf(false) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("Ver", selected = true, Modifier.weight(1f)) { actions.open(tripId) }
            BigButton("GPX", selected = false, Modifier.weight(1f)) { actions.exportGpx(tripId) }
            BigButton("Borrar", selected = false, Modifier.weight(1f)) { asking = true }
        }
        if (exporting?.tripId == tripId) Text(exporting.message)
        if (asking) DeleteTripDialog(onDelete = { actions.delete(tripId) }, onDismiss = { asking = false })
    }
