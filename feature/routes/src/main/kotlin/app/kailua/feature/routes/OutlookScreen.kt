package app.kailua.feature.routes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.kailua.core.domain.routes.Ahead
import app.kailua.core.domain.routes.Change
import app.kailua.core.domain.routes.ChangeKind
import app.kailua.core.domain.routes.SpeedBasis
import app.kailua.core.ui.AlertBox
import app.kailua.core.ui.AngleChip
import app.kailua.core.ui.BigButton
import app.kailua.core.ui.EstimatedMark
import app.kailua.core.ui.IconButton
import app.kailua.core.ui.KailuaIcons
import app.kailua.core.ui.NO_DATA
import app.kailua.core.ui.NumberStyle
import app.kailua.core.ui.PanelBox
import app.kailua.core.ui.QuietButton
import app.kailua.core.ui.bearing
import app.kailua.core.ui.clockText
import app.kailua.core.ui.decimal
import app.kailua.core.ui.duration
import app.kailua.core.ui.knots
import kotlin.math.roundToInt

data class OutlookActions(
    val close: () -> Unit = {},
    val leaveIn: (hours: Int) -> Unit = {},
    val setKnots: (Double) -> Unit = {},
    val refresh: () -> Unit = {},
    val start: () -> Unit = {},
    val stop: () -> Unit = {},
)

@Composable
internal fun OpenedRoute(state: OpenedRouteState, viewModel: RoutesViewModel) {
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(state.route, owner) { owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { viewModel.keepFresh(state.route) } }
    val measured by viewModel.trueWindKnots.collectAsStateWithLifecycle()
    OutlookScreen(
        state = state,
        measuredKnots = measured,
        actions = OutlookActions(
            close = viewModel::close,
            leaveIn = viewModel::leaveIn,
            setKnots = viewModel::setKnots,
            refresh = { viewModel.refresh(state.route) },
            start = { viewModel.start(state.route.id) },
            stop = viewModel::stopFollowing,
        ),
    )
}

/** El viento que viene en una derrota: antes de salir, probando a qué hora conviene; navegándola, desde donde se está. */
@Composable
fun OutlookScreen(state: OpenedRouteState, measuredKnots: Double?, actions: OutlookActions, modifier: Modifier = Modifier) = Column(
    modifier = modifier
        .testTag("lo que viene")
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp)
        .padding(bottom = 16.dp)
        .widthIn(max = 640.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
) {
    val colors = MaterialTheme.colorScheme
    val outlook = state.outlook
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(KailuaIcons.Back, "Volver a las derrotas", onClick = actions.close)
        Column(Modifier.weight(1f)) {
            Text(state.route.name, style = MaterialTheme.typography.headlineSmall)
            Text(
                if (state.isFollowed) "En marcha" else "${state.route.points.size} puntos · ${decimal(state.route.miles)} mn",
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    state.weather.problem(state.nowMs)?.let { (title, hint) -> AlertBox(title, hint) }
    if (!state.isFollowed) {
        Stepper(
            label = "Si salís",
            value = if (state.hoursAhead == 0) "Ahora" else clockText(outlook.ahead.first().atMs, state.nowMs).replaceFirstChar(Char::uppercase),
            onLess = { actions.leaveIn(state.hoursAhead - 1) }.takeIf { state.hoursAhead > 0 },
            onMore = { actions.leaveIn(state.hoursAhead + 1) }.takeIf { state.hoursAhead < RoutesViewModel.MAX_HOURS_AHEAD },
        )
        Stepper(
            label = "Velocidad, a mano",
            value = knots(state.knots),
            onLess = { actions.setKnots(state.knots - KNOTS_STEP) }.takeIf { state.knots > RoutesViewModel.MIN_KNOTS },
            onMore = { actions.setKnots(state.knots + KNOTS_STEP) }.takeIf { state.knots < RoutesViewModel.MAX_KNOTS },
        )
    }
    Arrival(state)
    if (state.isFollowed) outlook.ahead.first().wind?.let { wind -> measuredKnots?.let { Now(it, comparison(it, wind)) } }
    outlook.changes.take(3).forEach { ChangeRow(it, state.nowMs) }
    if (state.weather.forecast == null && !state.weather.failed) Text("Bajando el pronóstico…", style = MaterialTheme.typography.titleMedium)
    // La marea se sabe sin internet: aunque falte el viento, algo se puede decir.
    if (outlook.ahead.any { it.wind != null || it.current != null }) Hours(outlook.ahead, state.nowMs)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuietButton(
            text = if (state.weather.refreshing) "Bajando…" else "Actualizar",
            modifier = Modifier.weight(1f),
            icon = KailuaIcons.Refresh,
            enabled = !state.weather.refreshing,
            onClick = actions.refresh,
        )
        if (state.isFollowed) QuietButton("Dejar de seguirla", Modifier.weight(1.3f), KailuaIcons.Close, onClick = actions.stop)
    }
    if (!state.isFollowed) BigButton("Arrancar ahora", selected = true, Modifier.fillMaxWidth(), KailuaIcons.Play, onClick = actions.start)
    Text(state.sourceText(), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}

private const val KNOTS_STEP = 0.5

/** Un valor que se sube y se baja de a poco: con el barco moviéndose, más fácil que escribirlo. */
@Composable
private fun Stepper(label: String, value: String, onLess: (() -> Unit)?, onMore: (() -> Unit)?) = Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
        Text(label, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        Text(value, style = MaterialTheme.typography.headlineSmall)
    }
    val button = Modifier.size(60.dp)
    BigButton("−", selected = false, button.semantics { contentDescription = "$label: menos" }, enabled = onLess != null) { onLess?.invoke() }
    BigButton("+", selected = false, button.semantics { contentDescription = "$label: más" }, enabled = onMore != null) { onMore?.invoke() }
}

@Composable
private fun Arrival(state: OpenedRouteState) = Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    val colors = MaterialTheme.colorScheme
    val outlook = state.outlook
    val arrivalMs = outlook.arrivalMs
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Llegada", style = MaterialTheme.typography.titleSmall)
            EstimatedMark()
        }
        Text(arrivalMs?.let { clockText(it, state.nowMs) } ?: NO_DATA, style = NumberStyle, fontSize = if (arrivalMs != null && clockText(arrivalMs, state.nowMs).length > 5) 34.sp else 52.sp)
    }
    Text(
        text = (arrivalMs?.let { "En ${duration(it - outlook.ahead.first().atMs)}. " } ?: "Falta más de un día. ") + state.speedText(),
        modifier = Modifier.weight(1f).padding(bottom = 6.dp),
        color = colors.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
}

private fun OpenedRouteState.speedText() = when (basis) {
    SpeedBasis.MADE_GOOD -> "Avanzando a ${knots(knots)}, como en la última media hora."
    SpeedBasis.BY_HAND -> if (isFollowed) "A ${knots(knots)}, puestos a mano hasta tener diez minutos navegados." else "Con bordos a 45° donde hagan falta, y la corriente."
}

@Composable
private fun Now(measuredKnots: Double, comparison: String) = PanelBox(Modifier.fillMaxWidth()) {
    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Viento real", style = MaterialTheme.typography.titleSmall)
                EstimatedMark()
            }
            Text(knots(measuredKnots), style = NumberStyle, fontSize = 34.sp)
        }
        Text(comparison, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun ChangeRow(change: Change, nowMs: Long) = Row(
    modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    val icon = when (change.kind) {
        ChangeKind.CURRENT_WITH, ChangeKind.CURRENT_AGAINST -> KailuaIcons.Waves
        ChangeKind.STRONGER -> KailuaIcons.ArrowUp
        ChangeKind.WEAKER -> KailuaIcons.ArrowDown
        else -> KailuaIcons.Wind
    }
    Icon(icon, contentDescription = null, Modifier.size(28.dp))
    Column {
        Text(change.title(nowMs), style = MaterialTheme.typography.titleMedium)
        Text(change.hint(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Hora por hora, en el lugar donde se va a estar. */
@Composable
private fun Hours(ahead: List<Ahead>, nowMs: Long) = Column {
    val colors = MaterialTheme.colorScheme
    ahead.forEachIndexed { index, it ->
        if (index > 0) HorizontalDivider(thickness = 2.dp, color = colors.outlineVariant)
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(vertical = 6.dp).semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.width(76.dp)) {
                val label = clockText(it.atMs, nowMs)
                Text(label.takeLast(5), style = MaterialTheme.typography.titleLarge)
                val note = if (it.isArrival) "llegada" else label.dropLast(5).trim().ifEmpty { null }
                note?.let { text -> Text(text, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
            }
            Column(Modifier.weight(1f)) {
                WindAhead(it)
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(KailuaIcons.Waves, contentDescription = "Corriente", Modifier.size(20.dp), tint = colors.onSurfaceVariant)
                    Text(it.current?.text() ?: "sin dato", style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

@Composable
private fun WindAhead(ahead: Ahead) {
    val colors = MaterialTheme.colorScheme
    val wind = ahead.wind
    if (wind == null) {
        Text("Sin pronóstico de viento para esta hora", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("${wind.knots.roundToInt()} kn", style = MaterialTheme.typography.titleLarge)
            Text(
                if (wind.isDisputed) wind.disputeText() else wind.gustText(),
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Column(Modifier.weight(1.15f)) {
            val twa = ahead.twaDeg
            if (twa == null) {
                Text("variable", style = MaterialTheme.typography.titleSmall)
            } else {
                AngleChip(twa)
                Text(
                    "${ahead.pointOfSail!!.label} · del ${bearing(wind.fromDeg!!)}",
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

private fun OpenedRouteState.sourceText(): String {
    val downloaded = weather.forecast?.let { "Bajado hace ${duration(nowMs - it.downloadedMs)}. " }.orEmpty()
    return downloaded + "El ángulo es entre el viento y la derrota. Pronóstico: promedio de ECMWF, GFS e ICON, por Open-Meteo (CC BY 4.0). " +
        "Corriente orientativa: modelo de Mercator Ocean cada 8 km (información del Servicio Marino de Copernicus de la UE), y donde no llega, la marea. " +
        "No reemplaza los avisos oficiales, y Kailua no avisa de bajos ni de obstáculos."
}
