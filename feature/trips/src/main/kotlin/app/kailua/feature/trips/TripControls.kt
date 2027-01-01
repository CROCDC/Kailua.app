package app.kailua.feature.trips

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.trips.Engine
import app.kailua.core.domain.trips.EngineUse
import app.kailua.core.domain.trips.CurrentTrip
import app.kailua.core.domain.trips.GAP_MS
import app.kailua.core.domain.trips.TripAdvice
import app.kailua.core.ui.AlertBox
import app.kailua.core.ui.BigButton
import app.kailua.core.ui.FurlChoice
import app.kailua.core.ui.HeadsailChoice
import app.kailua.core.ui.IconButton
import app.kailua.core.ui.KailuaIcons
import app.kailua.core.ui.MainsailChoice
import app.kailua.core.ui.PanelBox
import app.kailua.core.ui.QuietButton
import app.kailua.core.ui.SailChoice
import app.kailua.core.ui.Segmented
import app.kailua.core.ui.decimal
import app.kailua.core.ui.duration

/**
 * Lo de la salida que se toca navegando, para poner al pie de los instrumentos: empezarla,
 * contestar una sugerencia, y en curso el motor, las velas, una nota y terminarla.
 *
 * @param roomy hay lugar para todo a la vista, como en la tablet. Si no, las velas van en una hoja.
 */
@Composable
fun TripControlsRoute(roomy: Boolean, modifier: Modifier = Modifier, viewModel: TripsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val advice by viewModel.advice.collectAsStateWithLifecycle()
    state?.let {
        TripControls(
            state = it,
            advice = advice,
            roomy = roomy,
            actions = TripsActions(
                start = viewModel::start,
                finish = viewModel::finish,
                resumeLast = viewModel::resumeLast,
                setSails = viewModel::setSails,
                setEngine = viewModel::setEngine,
                addNote = viewModel::addNote,
                accept = viewModel::accept,
                acceptOther = viewModel::acceptOther,
                reject = viewModel::reject,
            ),
            modifier = modifier,
        )
    }
}

@Composable
fun TripControls(state: TripsState, advice: TripAdvice?, roomy: Boolean, actions: TripsActions, modifier: Modifier = Modifier) =
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val current = state.current
        current?.gapText(state.nowMs)?.let { AlertBox("Sin grabar", it) }
        when {
            advice != null -> Advice(advice, actions)
            current == null -> StartTrip(state, actions)
            roomy -> AllControls(current, state, actions)
            else -> BriefControls(current, state, actions)
        }
    }

/** La sugerencia aparece donde se está mirando, y se contesta con un toque. */
@Composable
internal fun Advice(advice: TripAdvice, actions: TripsActions) = PanelBox(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(advice.question, style = MaterialTheme.typography.titleLarge)
        val other = advice.other
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton(advice.accept, selected = true, Modifier.weight(2f)) { actions.accept(advice) }
            if (other == null) {
                BigButton(advice.reject, selected = false, Modifier.weight(1f)) { actions.reject(advice) }
            } else {
                BigButton(other, selected = true, Modifier.weight(2f)) { actions.acceptOther(advice) }
            }
        }
        if (other != null) BigButton(advice.reject, selected = false, Modifier.fillMaxWidth()) { actions.reject(advice) }
    }
}

@Composable
internal fun StartTrip(state: TripsState, actions: TripsActions) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    BigButton("Empezar salida", selected = true, Modifier.fillMaxWidth().heightIn(min = 64.dp), KailuaIcons.Play, onClick = actions.start)
    if (state.canResume) QuietButton("Seguir la que terminó recién", Modifier.fillMaxWidth(), onClick = actions.resumeLast)
}

/** En una tira: el motor con un toque, y las velas puestas, que abren la hoja para cambiarlas. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BriefControls(current: CurrentTrip, state: TripsState, actions: TripsActions) {
    var open by rememberSaveable { mutableStateOf(false) }
    BoxWithConstraints {
        val setEngine = @Composable { modifier: Modifier -> EngineChoice(current, actions, modifier, height = 56.dp) }
        val sails = @Composable { modifier: Modifier -> SailsButton(current, state, modifier.heightIn(min = 56.dp)) { open = true } }
        if (maxWidth >= 380.dp) {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                setEngine(Modifier.weight(1.3f).fillMaxHeight())
                sails(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            // En un teléfono angosto las tres opciones no se leen en media pantalla.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                setEngine(Modifier.fillMaxWidth())
                sails(Modifier.fillMaxWidth())
            }
        }
    }
    if (open) {
        ModalBottomSheet(
            onDismissRequest = { open = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp).navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Velas", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    IconButton(KailuaIcons.Close, "Cerrar las velas") { open = false }
                }
                if (current.trip.source != DataSource.LIVE) Text(SIMULATED_TRIP, style = MaterialTheme.typography.titleSmall)
                SailChoice(current.rig.sails, state.headsails, onChange = actions.setSails)
                if (current.rig.engineOn) {
                    Text("Potencia del motor", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleLarge)
                    PowerChoice(current.rig.engineUse, Modifier.fillMaxWidth(), actions.setEngine)
                }
                NoteAndFinish(actions, Modifier.padding(top = 6.dp), finish = "Terminar salida") { open = false }
            }
        }
    }
}

/** Las velas puestas y cómo va la salida. Abre la hoja para cambiarlas. */
@Composable
private fun SailsButton(current: CurrentTrip, state: TripsState, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.semantics { role = Role.Button },
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        contentColor = colors.primary,
        border = BorderStroke(2.dp, colors.primary),
    ) {
        Row(Modifier.padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = current.rig.sails.label.keepPercents(),
                    autoSize = TextAutoSize.StepBased(minFontSize = 13.sp, maxFontSize = 18.sp, stepSize = 1.sp),
                    fontWeight = FontWeight.Bold,
                    lineHeight = 20.sp,
                    maxLines = 2, // con la de proa a medio enrollar no entran en uno
                )
                val style = MaterialTheme.typography.bodySmall
                Text(
                    text = current.progress(state.nowMs),
                    color = colors.onSurfaceVariant,
                    style = style,
                    autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = style.fontSize, stepSize = 1.sp),
                    maxLines = 1,
                )
            }
            Icon(KailuaIcons.ChevronUp, contentDescription = "Cambiar las velas")
        }
    }
}

/** Todo a la vista: en la tablet cada cambio es un solo toque. */
@Composable
private fun AllControls(current: CurrentTrip, state: TripsState, actions: TripsActions) = PanelBox(Modifier.fillMaxWidth()) {
    BoxWithConstraints(Modifier.padding(12.dp)) {
        val oneRow = maxWidth >= 900.dp
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            var writing by rememberSaveable { mutableStateOf(false) }
            if (writing) {
                NoteEditor(onNote = actions.addNote, onDone = { writing = false })
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("En salida · ${current.progress(state.nowMs)}", style = MaterialTheme.typography.titleLarge, maxLines = 1)
                        if (current.trip.source != DataSource.LIVE) Text(SIMULATED_TRIP, style = MaterialTheme.typography.bodyMedium)
                    }
                    QuietButton("Anotar", icon = KailuaIcons.Pencil) { writing = true }
                    QuietButton("Terminar", icon = KailuaIcons.Flag, onClick = actions.finish)
                }
            }
            val sails = current.rig.sails
            if (oneRow) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Cuánto va de la de proa usa el lugar que ya ocupa la segunda tira de esas velas.
                    Column(Modifier.weight(1.7f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            EngineChoice(current, actions, Modifier.width(290.dp), height = 64.dp)
                            MainsailChoice(sails, Modifier.weight(1f).heightIn(min = 64.dp), actions.setSails)
                        }
                        Furl(current, actions)
                        Power(current, actions)
                    }
                    HeadsailChoice(sails, state.headsails, Modifier.weight(1f), actions.setSails)
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EngineChoice(current, actions, Modifier.weight(1.35f), height = 60.dp)
                    MainsailChoice(sails, Modifier.weight(1.7f).heightIn(min = 60.dp), actions.setSails)
                }
                Power(current, actions)
                HeadsailChoice(sails, state.headsails, Modifier.fillMaxWidth(), actions.setSails)
                Furl(current, actions)
            }
        }
    }
}

/** Solo con una vela de proa puesta. */
@Composable
private fun Furl(current: CurrentTrip, actions: TripsActions) {
    if (current.rig.sails.headsail == null) return
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Proa", style = MaterialTheme.typography.titleMedium)
        FurlChoice(current.rig.sails, Modifier.weight(1f), actions.setSails)
    }
}

/** Solo con un motor prendido: a vela no hay nada que marcar. */
@Composable
private fun Power(current: CurrentTrip, actions: TripsActions) {
    if (!current.rig.engineOn) return
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Potencia", style = MaterialTheme.typography.titleMedium)
        PowerChoice(current.rig.engineUse, Modifier.weight(1f), actions.setEngine)
    }
}

/**
 * A vela es sin motor: con las velas abajo y sin motor, el barco está al garete o fondeado. Elegir un
 * motor no toca las velas: vela y fuera de borda es un solo toque.
 */
@Composable
private fun EngineChoice(current: CurrentTrip, actions: TripsActions, modifier: Modifier, height: Dp) =
    Segmented(listOf(null) + Engine.entries, current.rig.engine, Engine?::choice, modifier, height) { actions.setEngine(EngineUse(it)) }

/** Cuánto se le da al motor. Ningún equipo de a bordo lo mide: es a ojo, y de a cuartos alcanza. */
@Composable
internal fun PowerChoice(use: EngineUse, modifier: Modifier = Modifier, onChange: (EngineUse) -> Unit) {
    // Si se guardó otra, se sigue viendo.
    val options = (listOf(null, 25, 50, 75, 100) + use.powerPercent).distinct()
    Segmented(
        options = options,
        selected = use.powerPercent,
        label = { it?.let { percent -> "$percent %" } ?: "Sin marcar" },
        modifier = modifier,
        describe = { it?.let { percent -> "Potencia al $percent %" } ?: "Potencia sin marcar" },
    ) { onChange(use.copy(powerPercent = it)) }
}

private fun Engine?.choice() = when (this) {
    null -> "A vela"
    Engine.INBOARD -> "A motor"
    Engine.OUTBOARD -> label
}

/** Anotar y terminar. Se escribe ahí mismo, sin tapar lo demás. */
@Composable
internal fun NoteAndFinish(actions: TripsActions, modifier: Modifier = Modifier, finish: String, onFinished: () -> Unit = {}) {
    var writing by rememberSaveable { mutableStateOf(false) }
    if (writing) {
        NoteEditor(onNote = actions.addNote, onDone = { writing = false }, modifier)
        return
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        QuietButton("Anotar", Modifier.weight(1f), KailuaIcons.Pencil) { writing = true }
        // Sin preguntar: si fue sin querer, se puede seguir.
        QuietButton(finish, Modifier.weight(1f), KailuaIcons.Flag) {
            onFinished()
            actions.finish()
        }
    }
}

@Composable
private fun NoteEditor(onNote: (String) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    var note by rememberSaveable { mutableStateOf("") }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Nota") }, singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("Guardar", selected = true, Modifier.weight(1f), enabled = note.isNotBlank()) {
                onNote(note.trim())
                onDone()
            }
            QuietButton("Cancelar", Modifier.weight(1f), onClick = onDone)
        }
    }
}

internal const val SIMULATED_TRIP = "Salida simulada: no cuenta para tu barco."

/** Lo que va de la salida: `1 h 24 min · 6,2 mn`. */
internal fun CurrentTrip.progress(nowMs: Long): String = "${duration(elapsedMs(nowMs))} · ${decimal(miles)} mn"

internal fun CurrentTrip.elapsedMs(nowMs: Long): Long = maxOf(nowMs, last?.atMs ?: trip.startedMs) - trip.startedMs

/** Null mientras llegan datos. */
internal fun CurrentTrip.gapText(nowMs: Long): String? {
    val lastMs = last?.atMs ?: trip.startedMs
    val silentMs = maxOf(nowMs, lastMs) - lastMs
    return if (silentMs > GAP_MS) "Hace ${duration(silentMs)} que no llegan datos. Queda marcado como hueco." else null
}
