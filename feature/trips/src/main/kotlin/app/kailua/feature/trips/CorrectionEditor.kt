package app.kailua.feature.trips

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kailua.core.domain.trips.Engine
import app.kailua.core.domain.trips.EngineUse
import app.kailua.core.domain.trips.SAME_CHANGE_MS
import app.kailua.core.domain.trips.TripAnalysis
import app.kailua.core.domain.trips.TripCorrection
import app.kailua.core.domain.trips.room
import app.kailua.core.ui.BigButton
import app.kailua.core.ui.EstimatedMark
import app.kailua.core.ui.IconButton
import app.kailua.core.ui.KailuaIcons
import app.kailua.core.ui.NumberStyle
import app.kailua.core.ui.QuietButton
import app.kailua.core.ui.SailChoice
import app.kailua.core.ui.Segmented
import app.kailua.core.ui.knots
import app.kailua.core.ui.sideAngle

/**
 * Corregir un cambio de velas o de motor, o una nota: cuándo fue y qué fue. Guardar queda siempre a la vista, y
 * hasta tocarlo no cambia nada.
 */
@Composable
internal fun CorrectionEditor(
    analysis: TripAnalysis,
    draft: TripCorrection.Placed,
    headsails: List<String>,
    correcting: Correcting,
    modifier: Modifier = Modifier,
) = Column(modifier.fillMaxSize()) {
    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(KailuaIcons.Back, "Volver a la salida") { correcting.edit(null) }
        Text(draft.title(analysis), style = MaterialTheme.typography.headlineSmall)
    }
    Column(
        modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (draft) {
            is TripCorrection.Change -> ChangeEditor(analysis, draft, headsails, correcting)
            is TripCorrection.Note -> {
                OutlinedTextField(draft.text, { correcting.edit(draft.copy(text = it)) }, Modifier.fillMaxWidth(), label = { Text("Nota") }, singleLine = true)
                MomentPicker(analysis, draft, correcting.edit)
                draft.original?.let { QuietButton("Borrar la nota", icon = KailuaIcons.Trash) { correcting.save(TripCorrection.RemoveNote(it)) } }
            }
        }
    }
    Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BigButton("Guardar", selected = true, Modifier.weight(1f), enabled = draft.isReady()) { correcting.save(draft) }
        BigButton("Cancelar", selected = false, Modifier.weight(1f)) { correcting.edit(null) }
    }
}

private fun TripCorrection.Placed.title(analysis: TripAnalysis) = when (this) {
    is TripCorrection.Change -> when (originalMs) {
        null -> "Agregar un cambio"
        analysis.record.trip.startedMs -> "Cómo saliste, ${hour(atMs)}"
        else -> "Corregir el cambio"
    }
    is TripCorrection.Note -> if (original == null) "Agregar una nota" else "Corregir la nota"
}

private fun TripCorrection.Placed.isReady() = when (this) {
    is TripCorrection.Change -> sails != null || engine != null
    is TripCorrection.Note -> text.isNotBlank()
}

/** Lo que no se toca sigue como venía, y se ve elegido igual: así se sabe qué había. */
@Composable
private fun ChangeEditor(analysis: TripAnalysis, draft: TripCorrection.Change, headsails: List<String>, correcting: Correcting) {
    val preview = remember(analysis, draft) { draft.preview(analysis.record) }
    val isStart = draft.originalMs == analysis.record.trip.startedMs
    if (!isStart) MomentPicker(analysis, draft, correcting.edit)
    Text("Motor", style = MaterialTheme.typography.titleLarge)
    val use = preview.rig.engineUse
    Segmented(listOf(null) + Engine.entries, use.engine, Engine?::name, Modifier.fillMaxWidth()) { correcting.edit(draft.copy(engine = EngineUse(it))) }
    if (use.engine != null) {
        Text("Potencia", style = MaterialTheme.typography.titleMedium)
        PowerChoice(use, Modifier.fillMaxWidth()) { correcting.edit(draft.copy(engine = it)) }
    }
    Text("Velas", style = MaterialTheme.typography.titleLarge)
    SailChoice(preview.rig.sails, headsails) { correcting.edit(draft.copy(sails = it)) }
    Text(preview.text(draft), color = MaterialTheme.colorScheme.onSurfaceVariant)
    draft.originalMs?.takeIf { !isStart }?.let {
        QuietButton("Sacar este cambio", icon = KailuaIcons.Trash) { correcting.save(TripCorrection.RemoveChange(it)) }
    }
}

private fun Engine?.name() = when (this) {
    null -> "Ninguno"
    Engine.INBOARD -> "Interno"
    Engine.OUTBOARD -> label
}

/** Hasta cuándo vale lo corregido: sigue de largo por los cambios de lo otro. */
internal fun TripCorrection.Preview.text(draft: TripCorrection.Change): String {
    fun until(ms: Long?) = ms?.let { "hasta las ${hour(it)}" } ?: "hasta el final"
    val sails = until(sailsUntilMs).takeIf { draft.sails != null }
    val engine = until(engineUntilMs).takeIf { draft.engine != null }
    return when {
        sails == null && engine == null -> "Tocá lo que cambió: el motor, las velas o los dos."
        sails == null -> "El motor queda así $engine."
        engine == null -> "Las velas quedan así $sails."
        sails == engine -> "Queda así $sails."
        else -> "El motor queda así $engine, y las velas $sails."
    }
}

/**
 * Cuándo fue: sobre la velocidad se encuentra el momento, en la traza se ve dónde, y de a un minuto se ajusta. Con
 * lugar a lo ancho van al lado: acostado, una encima de la otra no se ven juntas.
 */
@Composable
private fun MomentPicker(analysis: TripAnalysis, draft: TripCorrection.Placed, onEdit: (TripCorrection.Placed) -> Unit) = BoxWithConstraints {
    val boat = analysis.at(draft.atMs)?.sample?.position
    if (maxWidth >= 560.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f)) { Track(analysis, height = 230.dp, boat, legend = false) }
            MomentControls(analysis, draft, onEdit, Modifier.weight(1f))
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Track(analysis, height = 190.dp, boat, legend = false)
            MomentControls(analysis, draft, onEdit)
        }
    }
}

@Composable
private fun MomentControls(
    analysis: TripAnalysis,
    draft: TripCorrection.Placed,
    onEdit: (TripCorrection.Placed) -> Unit,
    modifier: Modifier = Modifier,
) = Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val room = remember(analysis, draft) { analysis.room(draft) }
    val atMs = draft.atMs
    val now = analysis.at(atMs)
    fun pick(ms: Long) = onEdit(draft.movedTo(ms.coerceIn(room)))
    SpeedStrip(analysis, atMs, room, ::pick)
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(hour(atMs), style = NumberStyle, fontSize = 44.sp)
        Column {
            Text(now?.sogKnots?.let(::knots) ?: "Sin datos en ese momento", style = MaterialTheme.typography.titleMedium)
            now?.trueWind?.let { wind ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val text = "Viento " + listOfNotNull(knots(wind.speedKnots), wind.angleDeg?.let(::sideAngle)).joinToString(" a ")
                    Text(text, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium)
                    EstimatedMark()
                }
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BigButton("1 min antes", selected = false, Modifier.weight(1f), enabled = atMs > room.first) { pick(atMs - SAME_CHANGE_MS) }
        BigButton("1 min después", selected = false, Modifier.weight(1f), enabled = atMs < room.last) { pick(atMs + SAME_CHANGE_MS) }
    }
}
