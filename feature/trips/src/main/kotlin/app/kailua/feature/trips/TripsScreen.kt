package app.kailua.feature.trips

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.trips.EngineUse
import app.kailua.core.domain.trips.CurrentTrip
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.trips.TripAdvice
import app.kailua.core.domain.trips.TripSummary
import app.kailua.core.ui.AlertBox
import app.kailua.core.ui.BigButton
import app.kailua.core.ui.Figure
import app.kailua.core.ui.KailuaDialog
import app.kailua.core.ui.KailuaIcons
import app.kailua.core.ui.QuietButton
import app.kailua.core.ui.decimal
import app.kailua.core.ui.shortDuration

data class TripsActions(
    val start: () -> Unit = {},
    val finish: () -> Unit = {},
    val resumeLast: () -> Unit = {},
    val setSails: (Sails) -> Unit = {},
    val setEngine: (EngineUse) -> Unit = {},
    val addNote: (String) -> Unit = {},
    val accept: (TripAdvice) -> Unit = {},
    val acceptOther: (TripAdvice) -> Unit = {},
    val reject: (TripAdvice) -> Unit = {},
    val open: (tripId: Long) -> Unit = {},
    val exportGpx: (tripId: Long) -> Unit = {},
    val delete: (tripId: Long) -> Unit = {},
)

/**
 * Las salidas: la que está en curso y las terminadas. Lo que se toca navegando está también en Navegar.
 *
 * @param openId la que se está mirando al lado, en una pantalla ancha.
 */
@Composable
fun TripsScreen(
    state: TripsState,
    advice: TripAdvice?,
    actions: TripsActions,
    modifier: Modifier = Modifier,
    exporting: TripExporting? = null,
    openId: Long? = null,
) = LazyColumn(
    modifier = modifier.testTag("salidas"),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    advice?.let { item { Advice(it, actions) } }
    val current = state.current
    if (current == null) {
        item { StartTrip(state, actions) }
        if (state.finished.isEmpty()) item { Text("Acá quedan tus salidas: la traza, las velas, el viento y los tiempos.") }
    } else {
        item { CurrentCard(current, state, actions, exporting, selected = current.trip.id == openId) }
    }
    items(state.finished, key = { it.trip.id }) { TripCard(it, actions, exporting, selected = it.trip.id == openId) }
}

@Composable
private fun CurrentCard(current: CurrentTrip, state: TripsState, actions: TripsActions, exporting: TripExporting?, selected: Boolean) =
    Card(selected, live = true, onClick = { actions.open(current.trip.id) }) {
        Heading("En curso", hoursText(current.trip.startedMs, null), simulated = current.trip.source != DataSource.LIVE)
        current.gapText(state.nowMs)?.let { AlertBox("Sin grabar", it) }
        Row(Modifier.fillMaxWidth()) {
            Figure("Duración", shortDuration(current.elapsedMs(state.nowMs)), Modifier.weight(1f))
            Figure("Distancia", decimal(current.miles), Modifier.weight(1f), unit = "mn")
        }
        // Lo mismo que al pie de los instrumentos: con la pantalla dividida, ahí no entra.
        BriefControls(current, state, actions)
        var asking by remember { mutableStateOf(false) }
        // Sin preguntar: si fue sin querer, se puede seguir.
        BigButton("Terminar salida", selected = false, Modifier.fillMaxWidth(), KailuaIcons.Flag, onClick = actions.finish)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton("GPX", Modifier.weight(1f), KailuaIcons.Share) { actions.exportGpx(current.trip.id) }
            QuietButton("Borrar", Modifier.weight(1f), KailuaIcons.Trash) { asking = true }
        }
        if (exporting?.tripId == current.trip.id) Text(exporting.message)
        if (asking) DeleteTripDialog(onDelete = { actions.delete(current.trip.id) }, onDismiss = { asking = false })
    }

@Composable
private fun TripCard(summary: TripSummary, actions: TripsActions, exporting: TripExporting?, selected: Boolean) =
    Card(selected, live = false, onClick = { actions.open(summary.trip.id) }) {
        val id = summary.trip.id
        Heading(dayText(summary.trip.startedMs), hoursText(summary.trip.startedMs, summary.trip.endedMs), simulated = summary.trip.source != DataSource.LIVE)
        Row(Modifier.fillMaxWidth()) {
            Figure("Distancia", decimal(summary.miles), Modifier.weight(1f), unit = "mn")
            Figure("Duración", shortDuration(summary.durationMs), Modifier.weight(1f))
            Figure("A vela", shortDuration(summary.sailingMs), Modifier.weight(1f))
        }
        var asking by remember { mutableStateOf(false) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton("GPX", Modifier.weight(1f), KailuaIcons.Share) { actions.exportGpx(id) }
            QuietButton("Borrar", Modifier.weight(1f), KailuaIcons.Trash) { asking = true }
        }
        if (exporting?.tripId == id) Text(exporting.message)
        if (asking) DeleteTripDialog(onDelete = { actions.delete(id) }, onDismiss = { asking = false })
    }

/** Toda la tarjeta abre la salida: no hace falta acertarle a un botón. */
@Composable
private fun Card(selected: Boolean, live: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().semantics { this.selected = selected },
        shape = RoundedCornerShape(16.dp),
        color = if (selected) colors.secondaryContainer else colors.surface,
        border = if (live || selected) BorderStroke(3.dp, colors.primary) else BorderStroke(2.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
    }
}

@Composable
private fun Heading(title: String, subtitle: String, simulated: Boolean) = Row(verticalAlignment = Alignment.CenterVertically) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(subtitle, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            if (simulated) {
                Text(
                    text = "SIMULADA",
                    modifier = Modifier.border(2.dp, colors.onSurfaceVariant, RoundedCornerShape(6.dp)).padding(horizontal = 5.dp),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
    Icon(KailuaIcons.ChevronRight, contentDescription = "Ver")
}

@Composable
internal fun DeleteTripDialog(onDelete: () -> Unit, onDismiss: () -> Unit) = KailuaDialog(
    title = "¿Borrar esta salida?",
    text = "No se puede recuperar.",
    confirm = "Borrarla",
    dismiss = "Cancelar",
    onConfirm = {
        onDismiss()
        onDelete()
    },
    onDismiss = onDismiss,
    confirmIcon = KailuaIcons.Trash,
)
