package app.kailua.feature.river

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.kailua.core.domain.river.RiverSource
import app.kailua.core.domain.river.TideOutlook
import app.kailua.core.domain.river.TideStation
import app.kailua.core.domain.river.TideTrend
import app.kailua.core.domain.river.TideTurn
import app.kailua.core.domain.river.WindStation
import app.kailua.core.ui.AlertBox
import app.kailua.core.ui.EstimatedMark
import app.kailua.core.ui.Figure
import app.kailua.core.ui.KailuaIcons
import app.kailua.core.ui.QuietButton
import app.kailua.core.ui.Segmented
import app.kailua.core.ui.ValueRow
import app.kailua.core.ui.clockText
import app.kailua.core.ui.decimal
import app.kailua.core.ui.duration
import app.kailua.core.ui.meters

@Composable
fun RiverRoute(viewModel: RiverViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, owner) { owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { viewModel.keepFresh() } }
    state?.let { RiverScreen(it, viewModel::choose, viewModel::refresh) }
}

/** La marea primero: si sube o baja, hasta dónde y cuándo. Después, el viento en la costa. */
@Composable
fun RiverScreen(state: RiverScreenState, onChoose: (TideStation) -> Unit, onRefresh: () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val wide = maxWidth >= 720.dp
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Segmented(TideStation.entries, state.tide.station, { it.title }, Modifier.fillMaxWidth(), height = 60.dp, onSelect = onChoose)
        if (wide) {
            Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                Group(Modifier.weight(1.2f)) { Tide(state.tide) }
                Group(Modifier.weight(1f)) { Wind(state) }
            }
        } else {
            Group { Tide(state.tide) }
            Group { Wind(state) }
        }
        Sources(state, onRefresh)
    }
}

@Composable
private fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp), content = content)

@Composable
private fun Tide(tide: TideOutlook) {
    val colors = MaterialTheme.colorScheme
    tide.alertAtMs?.let {
        val limit = "${decimal(tide.station.alertMeters!!)} m"
        val peak = tide.curve.maxBy { level -> level.meters }
        AlertBox(
            title = "Crecida: hasta ${decimal(peak.meters)} m",
            text = (if (it <= tide.nowMs) "Ya pasó los $limit de alerta." else "Pasaría los $limit de alerta a las ${clockText(it, tide.nowMs)}.") +
                " Lo máximo, ${clockText(peak.atMs, tide.nowMs)}.",
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        when (tide.trend) {
            TideTrend.RISING -> Icon(KailuaIcons.ArrowUp, contentDescription = null, Modifier.size(56.dp), tint = colors.onSurface)
            TideTrend.FALLING -> Icon(KailuaIcons.ArrowDown, contentDescription = null, Modifier.size(56.dp), tint = colors.onSurface)
            TideTrend.STEADY -> Icon(KailuaIcons.Minus, contentDescription = null, Modifier.size(56.dp), tint = colors.onSurface)
        }
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(tide.trend.label, color = colors.onSurface, style = MaterialTheme.typography.displaySmall)
            if (tide.trend != TideTrend.STEADY) Text(tide.rateText(), color = colors.onSurfaceVariant, style = MaterialTheme.typography.titleMedium)
        }
        EstimatedMark()
        Figure("Ahora", decimal(tide.nowMeters), unit = "m", size = 52.sp)
    }
    tide.turns.take(3).forEach { Turn(tide, it) }
    TideChart(tide)
    Column {
        Text(
            text = tide.measured?.let { "Medido: ${meters(it.meters)} hace ${duration(tide.nowMs - it.atMs)}." }
                ?: if (tide.station.measured) "Sin mediciones de estas horas." else "Acá nadie publica la altura: se calcula con la del Pilote Norden.",
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            text = "${tide.basisText()} Los metros se cuentan desde ${tide.station.zero}, no desde la carta.",
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** Hasta dónde llega y cuándo: lo que se quiere saber navegando. */
@Composable
private fun Turn(tide: TideOutlook, turn: TideTurn) = Row(
    modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text("${if (turn.high) "Pleamar" else "Bajamar"} ${clockText(turn.atMs, tide.nowMs)}", style = MaterialTheme.typography.titleLarge)
        Text(tide.changeText(turn), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
    }
    Figure("más o menos ${decimal(turn.marginMeters)} m", decimal(turn.meters), unit = "m", size = 38.sp)
}

@Composable
private fun Wind(state: RiverScreenState) {
    val nowMs = state.tide.nowMs
    Column {
        Text("Viento medido", style = MaterialTheme.typography.titleLarge)
        if (state.wind.isEmpty()) Text("Sin mediciones de estas horas.")
        WindStation.entries.forEach { station ->
            state.wind[station]?.let {
                ValueRow("${station.title} · ${it.fromText()}\nhace ${duration(nowMs - it.atMs)}", it.strengthText())
            }
        }
    }
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Lo que viene en ${state.tide.station.title}", style = MaterialTheme.typography.titleLarge)
            EstimatedMark()
        }
        if (state.windForecast.isEmpty()) Text("Sin pronóstico de viento.")
        state.windForecast.forEach { ValueRow("${clockText(it.atMs, nowMs)} · ${it.fromText()}", it.strengthText()) }
    }
}

@Composable
private fun Sources(state: RiverScreenState, onRefresh: () -> Unit) {
    val links = LocalUriHandler.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.failed.isNotEmpty() && !state.refreshing) {
            Text(
                if (state.failed.size == RiverSource.entries.size) {
                    "Sin internet. Queda lo último que se bajó."
                } else {
                    "No se pudo bajar ${state.failed.sorted().joinToString(" ni ") { it.label }}. Queda lo último que se bajó."
                },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton(
                text = if (state.refreshing) "Bajando…" else "Actualizar",
                modifier = Modifier.weight(1f),
                icon = KailuaIcons.Refresh,
                enabled = !state.refreshing,
                onClick = onRefresh,
            )
            QuietButton("Avisos del SHN", Modifier.weight(1f), icon = KailuaIcons.Alert) { links.openUri(SHN_WARNINGS) }
        }
        Text(
            "Altura del río: INA, con mediciones de Prefectura y de la CARP. Viento medido: METAR de los aeropuertos, por la NOAA. " +
                "Pronóstico de viento: Open-Meteo (CC BY 4.0). No reemplaza los avisos oficiales.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

private const val SHN_WARNINGS = "https://www.hidro.gov.ar/oceanografia/pronostico.asp"
