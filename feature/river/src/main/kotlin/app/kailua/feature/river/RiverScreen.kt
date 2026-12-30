package app.kailua.feature.river

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.kailua.core.domain.river.TideOutlook
import app.kailua.core.domain.river.TideStation
import app.kailua.core.domain.river.TideTrend
import app.kailua.core.domain.river.WindReading
import app.kailua.core.ui.clockText
import app.kailua.core.ui.AlertBox
import app.kailua.core.ui.EstimatedMark
import app.kailua.core.ui.KailuaIcons
import app.kailua.core.ui.NumberStyle
import app.kailua.core.ui.QuietButton
import app.kailua.core.ui.Segmented
import app.kailua.core.ui.decimal
import app.kailua.core.ui.duration
import kotlin.math.roundToInt

@Composable
fun RiverRoute(viewModel: RiverViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, owner) { owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { viewModel.keepFresh() } }
    state?.let { RiverScreen(it, viewModel::choose, viewModel::refresh) }
}

/**
 * Un lugar por vez, y de él dos cosas: el agua y el viento. De cada una, primero lo de ahora en grande y después lo que
 * viene. Lo demás va al pie.
 */
@Composable
fun RiverScreen(state: RiverScreenState, onChoose: (TideStation) -> Unit, onRefresh: () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val wide = maxWidth >= 720.dp
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Segmented(TideStation.entries, state.tide.station, { it.short }, Modifier.fillMaxWidth(), onSelect = onChoose)
        state.tide.alertAtMs?.let { AlertBox(state.tide.alertText(it), null) }
        if (wide) {
            Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                Water(state.tide, Modifier.weight(1f))
                Wind(state, Modifier.weight(1f))
            }
        } else {
            Water(state.tide)
            HorizontalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.outlineVariant)
            Wind(state)
        }
        Footer(state, onRefresh)
    }
}

/** Si sube o baja, cuánto hay ahora, y hasta dónde llega y cuándo. */
@Composable
private fun Water(tide: TideOutlook, modifier: Modifier = Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        val icon = when (tide.trend) {
            TideTrend.RISING -> KailuaIcons.ArrowUp
            TideTrend.FALLING -> KailuaIcons.ArrowDown
            TideTrend.STEADY -> KailuaIcons.Minus
        }
        Icon(icon, contentDescription = null, Modifier.size(32.dp), tint = colors.onSurface)
        Text(tide.trendText(), style = MaterialTheme.typography.headlineSmall)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
        Big(decimal(tide.nowMeters), "m") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Ahora", style = MaterialTheme.typography.titleMedium)
                EstimatedMark()
            }
        }
        tide.turns.firstOrNull()?.let { turn ->
            Icon(KailuaIcons.ArrowRight, contentDescription = "hasta", Modifier.padding(top = 18.dp).size(32.dp), tint = colors.onSurfaceVariant)
            Big(decimal(turn.meters), "m") {
                Text("${turn.title} ${clockText(turn.atMs, tide.nowMs)}", style = MaterialTheme.typography.titleMedium)
                Text(tide.awayText(turn), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    TideChart(tide)
    Text(tide.basisText(), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

/** Un número para leer de lejos, con lo que es abajo. */
@Composable
private fun Big(value: String, unit: String, size: Int = 64, caption: @Composable () -> Unit) = Column(Modifier.semantics(mergeDescendants = true) {}) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(value, style = NumberStyle, fontSize = size.sp, maxLines = 1, softWrap = false)
        Text(" $unit", Modifier.padding(bottom = (size / 8).dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleMedium)
    }
    caption()
}

@Composable
private fun Wind(state: RiverScreenState, modifier: Modifier = Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val colors = MaterialTheme.colorScheme
    val tide = state.tide
    val wind = state.wind
    Text("Viento", style = MaterialTheme.typography.headlineSmall)
    if (wind == null) {
        Text("Sin medición de estas horas en el aeropuerto de ${tide.station.wind.title}.", color = colors.onSurfaceVariant)
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            WindArrow(wind, 44.dp)
            Big(wind.knots.roundToInt().toString(), "kn") {}
            Column {
                wind.gustKnots?.let { Text("racha ${it.roundToInt()}", style = MaterialTheme.typography.headlineSmall) }
                Text(wind.fromText(), style = MaterialTheme.typography.titleMedium)
            }
        }
        Text("Aeropuerto de ${tide.station.wind.title}, hace ${duration(tide.nowMs - wind.atMs)}.", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
    if (state.windForecast.isNotEmpty()) {
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Lo que viene: viento y racha, en nudos", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            EstimatedMark()
        }
        Row(Modifier.fillMaxWidth()) { state.windForecast.forEach { Coming(it, Modifier.weight(1f)) } }
    }
}

/** Una hora del pronóstico, en una columna: se comparan de un vistazo. */
@Composable
private fun Coming(wind: WindReading, modifier: Modifier) = Column(
    modifier = modifier.semantics(mergeDescendants = true) {},
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(2.dp),
) {
    val colors = MaterialTheme.colorScheme
    Text(hourText(wind.atMs), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
    WindArrow(wind, 24.dp)
    Text(wind.knots.roundToInt().toString(), style = NumberStyle, fontSize = 30.sp)
    Text(wind.gustKnots?.roundToInt()?.toString().orEmpty(), color = colors.onSurfaceVariant, style = NumberStyle, fontSize = 20.sp)
}

/** Hacia dónde sopla, con el norte arriba. Si es variable, nada. */
@Composable
private fun WindArrow(wind: WindReading, size: Dp, modifier: Modifier = Modifier) {
    val from = wind.fromDeg
    if (from == null) {
        Icon(KailuaIcons.Minus, contentDescription = null, modifier.size(size), tint = MaterialTheme.colorScheme.outlineVariant)
    } else {
        Icon(KailuaIcons.ArrowDown, contentDescription = null, modifier.size(size).rotate(from.toFloat()), tint = MaterialTheme.colorScheme.onSurface)
    }
}

/** Lo que hay que poder leer, pero no mirando el río. */
@Composable
private fun Footer(state: RiverScreenState, onRefresh: () -> Unit) {
    val links = LocalUriHandler.current
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (state.failed.isNotEmpty() && !state.refreshing) Text(failureText(state.failed), style = MaterialTheme.typography.titleSmall)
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
            "Los metros se cuentan desde ${state.tide.station.zero}, no desde la carta. Datos del INA, de la NOAA y de Open-Meteo. " +
                "No reemplaza los avisos oficiales.",
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

private const val SHN_WARNINGS = "https://www.hidro.gov.ar/oceanografia/pronostico.asp"
