package app.kailua.feature.river

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import app.kailua.core.domain.river.TideTurn
import app.kailua.core.domain.river.WindReading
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
    state?.let { RiverScreen(it, viewModel::choose, viewModel::refresh, viewModel::addWidget) }
}

/**
 * Un lugar por vez, y de él dos cosas con la misma forma: el agua y el viento. De cada una, un solo número grande con lo
 * que hay ahora, una frase con lo que hace, de dónde sale, y lo que viene en una tabla. Lo demás va al pie.
 */
@Composable
fun RiverScreen(state: RiverScreenState, onChoose: (TideStation) -> Unit, onRefresh: () -> Unit, onAddWidget: () -> Unit) =
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 720.dp
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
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
                Wind(state)
            }
            Footer(state, onRefresh, onAddWidget)
        }
    }

/** Cuánta agua hay y si sube o baja; después, las próximas pleamares y bajamares, como en una tabla de mareas. */
@Composable
private fun Water(tide: TideOutlook, modifier: Modifier = Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Now(title = "Agua", value = decimal(tide.nowMeters), unit = "m", sentence = tide.trendText(), source = tide.basisText(), estimated = true) {
        val icon = when (tide.trend) {
            TideTrend.RISING -> KailuaIcons.ArrowUp
            TideTrend.FALLING -> KailuaIcons.ArrowDown
            TideTrend.STEADY -> KailuaIcons.Minus
        }
        Icon(icon, contentDescription = null, Modifier.size(ARROW), tint = MaterialTheme.colorScheme.onSurface)
    }
    Column { tide.turns.take(TURNS).forEachIndexed { index, turn -> TurnRow(tide, turn, next = index == 0) } }
    TideChart(tide)
}

/** Cuánto viento hay y de dónde viene; después, cómo sigue, hora por hora. */
@Composable
private fun Wind(state: RiverScreenState, modifier: Modifier = Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val airport = "Aeropuerto de ${state.tide.station.wind.title}"
    val wind = state.wind
    Now(
        title = "Viento",
        value = wind?.knots?.roundToInt()?.toString(),
        unit = "kn",
        sentence = wind?.sentence() ?: "Sin medición de estas horas",
        source = if (wind == null) "$airport." else "$airport, hace ${duration(state.tide.nowMs - wind.atMs)}.",
    ) { wind?.takeIf { it.fromDeg != null }?.let { WindArrow(it, ARROW) } }
    if (state.windForecast.isNotEmpty()) WindTable(state.windForecast, state.tide.nowMs)
}

/**
 * Lo de ahora, igual para el agua y para el viento: qué es, el número para leer de lejos con su flecha, lo que hace en una
 * frase, y de dónde sale.
 *
 * @param value null si no hay: no se pone un número que no existe.
 */
@Composable
private fun Now(
    title: String,
    value: String?,
    unit: String,
    sentence: String,
    source: String,
    estimated: Boolean = false,
    arrow: @Composable () -> Unit,
) = Column(Modifier.semantics(mergeDescendants = true) {}) {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = colors.onSurfaceVariant, style = MaterialTheme.typography.titleMedium)
        if (estimated) EstimatedMark()
    }
    if (value != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Number(value, unit, size = 76)
            arrow()
        }
    }
    Text(sentence, style = MaterialTheme.typography.titleLarge)
    Text(source, Modifier.padding(top = 2.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

/** Un número con su unidad, más chica, al lado. */
@Composable
private fun Number(value: String, unit: String, size: Int) = Row(verticalAlignment = Alignment.Bottom) {
    Text(value, style = NumberStyle, fontSize = size.sp, maxLines = 1, softWrap = false)
    Text(" $unit", Modifier.padding(bottom = (size / 8).dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleMedium)
}

/**
 * Una pleamar o una bajamar de las que vienen: cuándo, hasta dónde llega y cuánto puede errar.
 *
 * @param next la primera: dice además cuánto falta.
 */
@Composable
private fun TurnRow(tide: TideOutlook, turn: TideTurn, next: Boolean) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.ruleAbove().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(turn.title, Modifier.widthIn(min = 88.dp), style = MaterialTheme.typography.titleMedium)
        Column(Modifier.weight(1f)) {
            Text(clockText(turn.atMs, tide.nowMs), style = MaterialTheme.typography.titleMedium)
            if (next) Text(tide.awayText(turn), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        Number(decimal(turn.meters), "m", size = 30)
        Text(turn.marginText, Modifier.widthIn(min = 38.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Las horas van en columnas, para compararlas de un vistazo, y cada fila dice qué es. */
@Composable
private fun WindTable(forecast: List<WindReading>, nowMs: Long) = Column(Modifier.fillMaxWidth().ruleAbove().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
    val colors = MaterialTheme.colorScheme
    // El día va sobre su primera hora, y solo si alguna no es de hoy: a la noche, «2 h» sola confunde.
    val days = forecast.map { dayText(it.atMs, nowMs) }
    if (days.any { it != dayText(nowMs, nowMs) }) {
        WindRow("", forecast.indices.toList()) {
            val day = days[it].takeIf { day -> days.indexOf(day) == it }.orEmpty()
            Text(day, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)
        }
    }
    WindRow("", forecast) { Text(hourText(it.atMs), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall) }
    WindRow("", forecast) { WindArrow(it, 24.dp) }
    WindRow("viento", forecast) { Text(it.knots.roundToInt().toString(), style = NumberStyle, fontSize = 30.sp) }
    WindRow("racha", forecast) { Text(it.gustKnots?.roundToInt()?.toString().orEmpty(), color = colors.onSurfaceVariant, style = NumberStyle, fontSize = 22.sp) }
}

/** Una fila de la tabla: su nombre, y una celda por hora. */
@Composable
private fun <T> WindRow(label: String, hours: List<T>, cell: @Composable (T) -> Unit) = Row(
    modifier = Modifier.semantics(mergeDescendants = true) {},
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(label, Modifier.width(LABELS), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, softWrap = false)
    hours.forEach { Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { cell(it) } }
}

/** Hacia dónde sopla, con el norte arriba. Si es variable, una raya tenue que le guarda el lugar. */
@Composable
private fun WindArrow(wind: WindReading, size: Dp, modifier: Modifier = Modifier) {
    val from = wind.fromDeg
    if (from == null) {
        Icon(KailuaIcons.Minus, contentDescription = null, modifier.size(size), tint = MaterialTheme.colorScheme.outlineVariant)
    } else {
        Icon(KailuaIcons.ArrowDown, contentDescription = null, modifier.size(size).rotate(from.toFloat()), tint = MaterialTheme.colorScheme.onSurface)
    }
}

/** La raya que separa lo de ahora de lo que viene, y un renglón del otro. */
@Composable
private fun Modifier.ruleAbove(): Modifier {
    val line = MaterialTheme.colorScheme.outlineVariant
    return drawBehind { drawLine(line, Offset.Zero, Offset(size.width, 0f), 2.dp.toPx()) }
}

/** Lo que hay que poder leer, pero no mirando el río. */
@Composable
private fun Footer(state: RiverScreenState, onRefresh: () -> Unit, onAddWidget: () -> Unit) {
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
        if (state.canAddWidget) QuietButton("Agregar el widget a la pantalla de inicio", Modifier.fillMaxWidth(), icon = KailuaIcons.SquarePlus, onClick = onAddWidget)
        Text(
            "Los metros se cuentan desde ${state.tide.station.zero}, no desde la carta, y ± es cuánto puede errar cada altura. " +
                "Datos del INA, de la NOAA y de Open-Meteo. No reemplaza los avisos oficiales.",
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** Las que entran sin correr la pantalla, y alcanzan para planear hasta mañana. */
private const val TURNS = 3
private val ARROW = 48.dp
private val LABELS = 62.dp
private const val SHN_WARNINGS = "https://www.hidro.gov.ar/oceanografia/pronostico.asp"
