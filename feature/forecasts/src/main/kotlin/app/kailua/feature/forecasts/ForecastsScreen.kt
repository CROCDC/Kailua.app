package app.kailua.feature.forecasts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.kailua.core.domain.forecast.CrossingForecast
import app.kailua.core.domain.forecast.ForecastKey
import app.kailua.core.domain.forecast.ForecastNote
import app.kailua.core.domain.forecast.ForecastSource
import app.kailua.core.ui.BigButton
import app.kailua.core.ui.KailuaIcons
import app.kailua.core.ui.ListRow
import app.kailua.core.ui.QuietButton
import app.kailua.core.ui.WindTable
import app.kailua.core.ui.ruleAbove

/** Shows nothing: brings the forecasts while the app is in view, whatever the section. */
@Composable
fun ForecastsSync(viewModel: ForecastsViewModel = hiltViewModel()) {
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, owner) { owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { viewModel.keepFresh() } }
}

@Composable
fun ForecastsRoute(viewModel: ForecastsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    state?.let { ForecastsScreen(it, viewModel::choose, viewModel::refresh, viewModel::setKey) }
}

/** The next crossing, read whole from top to bottom; below, the other ones. */
@Composable
fun ForecastsScreen(state: ForecastsScreenState, onChoose: (String) -> Unit, onRefresh: () -> Unit, onKey: (String) -> Boolean) =
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 720.dp
        var typing by rememberSaveable { mutableStateOf(false) }
        // Each crossing starts at its top, not where the previous one was left.
        key(state.shown?.id) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                if (!state.hasKey || typing) {
                    KeyForm { typed -> onKey(typed).also { if (it) typing = false } }
                    return@Column
                }
                val shown = state.shown
                if (shown == null) {
                    Column {
                        Text("Todavía no hay pronósticos", style = MaterialTheme.typography.titleLarge)
                        Text("Aparecen acá cuando se suben con la skill. Si ya subiste uno, revisá la clave.")
                    }
                } else {
                    Heading(shown, state.nowMs)
                    if (wide) {
                        Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                            Written(shown, state.nowMs, Modifier.weight(1f))
                            Screenshots(shown.images, Modifier.weight(1f))
                        }
                    } else {
                        Written(shown, state.nowMs)
                        Screenshots(shown.images)
                    }
                }
                if (state.others.isNotEmpty()) Others(state.others, state.nowMs, onChoose)
                Footer(state, onRefresh) { typing = true }
            }
        }
    }

@Composable
private fun Heading(forecast: CrossingForecast, nowMs: Long) = Column {
    Text(forecast.route, style = MaterialTheme.typography.headlineMedium)
    Text(fullDay(forecast.day), style = MaterialTheme.typography.titleLarge)
    Text(forecast.reviewedText(nowMs), Modifier.padding(top = 2.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun Written(forecast: CrossingForecast, nowMs: Long, modifier: Modifier = Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(20.dp)) {
    forecast.sources.forEach { Source(it, nowMs) }
    forecast.notes.forEach { Note(it) }
}

@Composable
private fun Source(source: ForecastSource, nowMs: Long) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    val columns = source.columns()
    Text(source.name, style = MaterialTheme.typography.titleLarge)
    // A crossing of two days goes in two tables: in one, the numbers would not fit.
    columns.chunked(COLUMNS).forEach { WindTable(it, nowMs, current = columns.current(nowMs)) }
}

@Composable
private fun Note(note: ForecastNote) = Column(Modifier.fillMaxWidth().ruleAbove().padding(top = 8.dp)) {
    Text(note.title, style = MaterialTheme.typography.titleMedium)
    Text(note.text, style = MaterialTheme.typography.bodyLarge)
}

@Composable
private fun Others(others: List<CrossingForecast>, nowMs: Long, onChoose: (String) -> Unit) = Column {
    Text("Otros pronósticos", style = MaterialTheme.typography.titleLarge)
    others.forEach { ListRow("${fullDay(it.day)} · ${it.route}", it.reviewedText(nowMs)) { onChoose(it.id) } }
}

@Composable
private fun Footer(state: ForecastsScreenState, onRefresh: () -> Unit, onChangeKey: () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    if (state.failed && !state.refreshing) Text("No se pudo actualizar: puede no haber internet.", style = MaterialTheme.typography.titleSmall)
    state.shown?.let { Text(it.savedText(), style = MaterialTheme.typography.bodyMedium) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuietButton(
            text = if (state.refreshing) "Bajando…" else "Actualizar",
            modifier = Modifier.weight(1f),
            icon = KailuaIcons.Refresh,
            enabled = !state.refreshing,
            onClick = onRefresh,
        )
        QuietButton("Cambiar la clave", Modifier.weight(1f), onClick = onChangeKey)
    }
}

@Composable
private fun KeyForm(onSave: (String) -> Boolean) = Column(Modifier.widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    var typed by rememberSaveable { mutableStateOf("") }
    var wrong by rememberSaveable { mutableStateOf(false) }
    Text("Los pronósticos del cruce, también sin señal", style = MaterialTheme.typography.titleLarge)
    Text("Los que se suben con la skill se bajan acá con sus capturas. Hace falta la clave, una sola vez.")
    OutlinedTextField(
        value = typed,
        onValueChange = {
            typed = it
            wrong = false
        },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Clave") },
        isError = wrong,
        supportingText = { if (wrong) Text("No es una clave: son ${ForecastKey.LENGTH} letras y números.") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
    )
    BigButton("Guardar la clave", selected = true, Modifier.fillMaxWidth(), enabled = typed.isNotBlank()) { wrong = !onSave(typed) }
}

/** Those of a whole day, from 0 to 21. */
private const val COLUMNS = 8
