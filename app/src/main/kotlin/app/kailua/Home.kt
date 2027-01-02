package app.kailua

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.LinkStatus
import app.kailua.core.ui.IconButton
import app.kailua.core.ui.KailuaIcons
import app.kailua.core.ui.Segmented
import app.kailua.core.ui.SimulatedBanner
import app.kailua.core.ui.alert
import app.kailua.core.ui.failsToRecord
import app.kailua.core.ui.linkHint
import app.kailua.core.ui.linkTitle
import app.kailua.core.ui.onAlert
import app.kailua.feature.forecasts.ForecastsRoute
import app.kailua.feature.forecasts.ForecastsSync
import app.kailua.feature.instruments.InstrumentsRoute
import app.kailua.feature.logs.AppLogRoute
import app.kailua.feature.logs.InstrumentLogsRoute
import app.kailua.feature.navionics.NavionicsRoute
import app.kailua.feature.panel.PanelRoute
import app.kailua.feature.river.RiverRoute
import app.kailua.feature.settings.SettingsRoute
import app.kailua.feature.status.StatusRoute
import app.kailua.feature.trips.TripControlsRoute
import app.kailua.feature.trips.TripsRoute
import app.kailua.feature.update.UpdateHost

/**
 * Las secciones de la app. Sumar una es agregar su entrada acá: la barra reparte el lugar sola.
 * Cada módulo es una pantalla; lo que una sección junta de dos módulos se arma acá, que es quien
 * los conoce a todos.
 */
private enum class Destination(val title: String, val icon: ImageVector, val content: @Composable () -> Unit) {
    NAVIGATE("Navegar", KailuaIcons.Sailboat, { InstrumentsRoute { roomy -> TripControlsRoute(roomy) } }),
    RIVER("Río", KailuaIcons.Waves, { River() }),
    TRIPS("Salidas", KailuaIcons.Route, { TripsRoute() }),
    BOAT("Barco", KailuaIcons.Gauge, { Boat() }),
    SETTINGS("Ajustes", KailuaIcons.Sliders, { SettingsRoute(panel = { PanelRoute() }, navionics = { NavionicsRoute() }) }),
}

/**
 * La barra va abajo con la pantalla parada, donde llega el pulgar, y al costado acostada, para no
 * gastar alto. Arriba de todo, en todas las pantallas: si no es el barco, y cómo está la conexión.
 *
 * @param riverRequests las veces que pidieron abrirla en Río, que es como la abre el widget. Cada pedido nuevo lleva ahí;
 *   después se va adonde se toque.
 */
@Composable
fun Home(session: BoatSession, night: Boolean, riverRequests: Int = 0, onNight: (Boolean) -> Unit) = Surface(Modifier.fillMaxSize()) {
    var current by rememberSaveable { mutableStateOf(if (riverRequests > 0) Destination.RIVER else Destination.NAVIGATE) }
    // Aparte del valor inicial: si Android la había cerrado, vuelve en la sección guardada, y el pedido llega después.
    LaunchedEffect(riverRequests) { if (riverRequests > 0) current = Destination.RIVER }
    // Cada sección queda como se la dejó: volver a Barco no la devuelve a la primera solapa.
    val sections = rememberSaveableStateHolder()
    // Except that the widget opens the river as it is now, even if the forecasts were left open.
    val place = if (current == Destination.RIVER) "${current.name} $riverRequests" else current.name
    Column(Modifier.safeDrawingPadding()) {
        SimulatedBanner(session.source)
        UpdateHost()
        ForecastsSync()
        BoxWithConstraints(Modifier.weight(1f)) {
            val sideways = maxWidth > maxHeight
            val short = maxHeight < 480.dp
            val status: @Composable ColumnScope.(Boolean) -> Unit = { withNight ->
                StatusStrip(session, short, night.takeIf { withNight }, onNight) { current = Destination.BOAT }
                Box(Modifier.weight(1f)) { sections.SaveableStateProvider(place) { current.content() } }
            }
            if (sideways) {
                Row {
                    Rail(current, short, night, onNight) { current = it }
                    Column(Modifier.weight(1f)) { status(short) }
                }
            } else {
                Column {
                    status(true)
                    Bar(current) { current = it }
                }
            }
        }
    }
}

/**
 * La conexión y la grabación, siempre a la vista. Lo que anda mal va en amarillo, y tocarlo lleva
 * a Barco, donde se arregla.
 *
 * @param night null si el cambio a noche está en otro lado.
 */
@Composable
private fun StatusStrip(session: BoatSession, short: Boolean, night: Boolean?, onNight: (Boolean) -> Unit, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val wrong = session.link != LinkStatus.CONNECTED || session.failsToRecord
    val ink = if (wrong) colors.onAlert else colors.onSurfaceVariant
    Row(
        modifier = Modifier
            .padding(horizontal = if (wrong) 12.dp else 0.dp, vertical = if (wrong && !short) 4.dp else 0.dp)
            .fillMaxWidth()
            .height(if (short) 36.dp else 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (wrong) colors.alert else colors.surface)
            .clickable(onClickLabel = "Ver el barco", role = Role.Button, onClick = onOpen)
            .padding(start = if (wrong) 12.dp else 16.dp, end = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val dot = Modifier.size(12.dp)
        if (session.isRecording) Box(dot.background(colors.onSurface, CircleShape)) else Box(dot.border(2.dp, ink, CircleShape))
        Text(
            text = session.linkTitle() + if (session.isRecording) " · Grabando" else " · Sin grabar",
            modifier = Modifier.weight(1f),
            color = ink,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (night != null) {
            IconButton(
                icon = if (night) KailuaIcons.Sun else KailuaIcons.Moon,
                name = if (night) "Tema de día" else "Tema de noche",
                tint = if (wrong) colors.onAlert else colors.primary,
            ) { onNight(!night) }
        }
    }
    if (wrong && !short) {
        session.linkHint()?.let {
            Text(it, Modifier.padding(horizontal = 16.dp).padding(bottom = 4.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Bar(current: Destination, onChoose: (Destination) -> Unit) = Column {
    Box(Modifier.fillMaxWidth().height(2.dp).background(MaterialTheme.colorScheme.outlineVariant))
    Row(Modifier.fillMaxWidth().selectableGroup()) {
        Destination.entries.forEach { NavItem(it.title, it.icon, it == current, Modifier.weight(1f).padding(top = 7.dp, bottom = 5.dp)) { onChoose(it) } }
    }
}

/** @param short acostado en un teléfono: entran las secciones justas, y el cambio a noche va arriba. */
@Composable
private fun Rail(current: Destination, short: Boolean, night: Boolean, onNight: (Boolean) -> Unit, onChoose: (Destination) -> Unit) = Row {
    Column(Modifier.width(if (short) 80.dp else 104.dp).fillMaxHeight().selectableGroup().padding(vertical = if (short) 0.dp else 12.dp)) {
        Destination.entries.forEach {
            val place = if (short) Modifier.weight(1f).fillMaxWidth() else Modifier.fillMaxWidth().padding(vertical = 8.dp)
            NavItem(it.title, it.icon, it == current, place) { onChoose(it) }
        }
        if (!short) {
            Spacer(Modifier.weight(1f))
            NavItem(
                title = if (night) "Día" else "Noche",
                icon = if (night) KailuaIcons.Sun else KailuaIcons.Moon,
                selected = false,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            ) { onNight(!night) }
        }
    }
    Box(Modifier.width(2.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
}

@Composable
private fun NavItem(title: String, icon: ImageVector, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).selectable(selected, role = Role.Tab, onClick = onClick).then(modifier),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Box(
            modifier = Modifier.size(64.dp, 32.dp).background(if (selected) colors.primary else colors.surface, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription = null, tint = if (selected) colors.onPrimary else colors.onSurfaceVariant) }
        Text(
            text = title,
            color = if (selected) colors.primary else colors.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

private enum class RiverTab(val title: String) { NOW("Ahora"), FORECASTS("Pronósticos") }

/** The river as it is now, and what was forecast for a crossing. */
@Composable
private fun River() = Column {
    var tab by rememberSaveable { mutableStateOf(RiverTab.NOW) }
    SectionTabs(RiverTab.entries, tab, { it.title }) { tab = it }
    when (tab) {
        RiverTab.NOW -> RiverRoute()
        RiverTab.FORECASTS -> ForecastsRoute()
    }
}

private enum class BoatTab(val title: String) { EQUIPMENT("Equipos"), LOGS("Registros"), APP("App") }

/** El barco y lo que quedó guardado de él: cómo anda cada equipo, lo que mandaron y lo que le pasó a la app. */
@Composable
private fun Boat() = Column {
    val context = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(BoatTab.EQUIPMENT) }
    SectionTabs(BoatTab.entries, tab, { it.title }) { tab = it }
    when (tab) {
        BoatTab.EQUIPMENT -> StatusRoute(onTurnOff = { context.startActivity(TurnOffActivity.intent(context)) })
        BoatTab.LOGS -> InstrumentLogsRoute()
        BoatTab.APP -> AppLogRoute()
    }
}

/** What a section that gathers several screens is showing. */
@Composable
private fun <T> SectionTabs(tabs: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) = Segmented(
    options = tabs,
    selected = selected,
    label = label,
    modifier = Modifier.padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 10.dp).widthIn(max = 420.dp).fillMaxWidth(),
    height = 50.dp,
    onSelect = onSelect,
)
