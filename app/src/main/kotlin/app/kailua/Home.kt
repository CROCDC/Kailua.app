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
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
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
import app.kailua.feature.instruments.InstrumentsRoute
import app.kailua.feature.logs.AppLogRoute
import app.kailua.feature.logs.InstrumentLogsRoute
import app.kailua.feature.panel.PanelRoute
import app.kailua.feature.river.RiverRoute
import app.kailua.feature.routes.RouteStripRoute
import app.kailua.feature.routes.RoutesRoute
import app.kailua.feature.settings.SettingsRoute
import app.kailua.feature.status.StatusRoute
import app.kailua.feature.trips.TripControlsRoute
import app.kailua.feature.trips.TripsRoute
import app.kailua.feature.update.UpdateHost

/** Las dos caras de Salidas: lo que se navegó, y por dónde se piensa ir. */
private enum class TripTab(val title: String) { SAILED("Navegadas"), ROUTES("Derrotas") }

/** Dónde se está. Lo comparten las secciones que llevan a otra. */
private class Whereabouts(section: MutableState<Destination>, tripTab: MutableState<TripTab>) {
    var section by section
    var tripTab by tripTab

    fun showRoutes() {
        section = Destination.TRIPS
        tripTab = TripTab.ROUTES
    }
}

/**
 * Las secciones de la app. Sumar una es agregar su entrada acá: la barra reparte el lugar sola.
 * Cada módulo es una pantalla; lo que una sección junta de dos módulos se arma acá, que es quien
 * los conoce a todos.
 */
private enum class Destination(val title: String, val icon: ImageVector, val content: @Composable (Whereabouts) -> Unit) {
    NAVIGATE("Navegar", KailuaIcons.Sailboat, { here -> Navigate(here) }),
    RIVER("Río", KailuaIcons.Waves, { RiverRoute() }),
    TRIPS("Salidas", KailuaIcons.Route, { here -> Trips(here) }),
    BOAT("Barco", KailuaIcons.Gauge, { Boat() }),
    SETTINGS("Ajustes", KailuaIcons.Sliders, { SettingsRoute { PanelRoute() } }),
}

/**
 * @param showRoutes llegó una derrota de otra app: hay que mostrarlas. Se avisa con [onRoutesShown].
 *
 * La barra va abajo con la pantalla parada, donde llega el pulgar, y al costado acostada, para no
 * gastar alto. Arriba de todo, en todas las pantallas: si no es el barco, y cómo está la conexión.
 */
@Composable
fun Home(
    session: BoatSession,
    night: Boolean,
    onNight: (Boolean) -> Unit,
    showRoutes: Boolean = false,
    onRoutesShown: () -> Unit = {},
) = Surface(Modifier.fillMaxSize()) {
    val section = rememberSaveable { mutableStateOf(Destination.NAVIGATE) }
    val tripTab = rememberSaveable { mutableStateOf(TripTab.SAILED) }
    val here = remember { Whereabouts(section, tripTab) }
    var current by section
    LaunchedEffect(showRoutes) {
        if (showRoutes) {
            here.showRoutes()
            onRoutesShown()
        }
    }
    // Cada sección queda como se la dejó: volver a Barco no la devuelve a la primera solapa.
    val sections = rememberSaveableStateHolder()
    Column(Modifier.safeDrawingPadding()) {
        SimulatedBanner(session.source)
        UpdateHost()
        BoxWithConstraints(Modifier.weight(1f)) {
            val sideways = maxWidth > maxHeight
            val short = maxHeight < 480.dp
            val status: @Composable ColumnScope.(Boolean) -> Unit = { withNight ->
                StatusStrip(session, short, night.takeIf { withNight }, onNight) { current = Destination.BOAT }
                Box(Modifier.weight(1f)) { sections.SaveableStateProvider(current.name) { current.content(here) } }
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

/** Los instrumentos, y al pie lo de la derrota y lo de la salida. */
@Composable
private fun Navigate(here: Whereabouts) = InstrumentsRoute { roomy ->
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RouteStripRoute(onOpen = here::showRoutes)
        TripControlsRoute(roomy)
    }
}

@Composable
private fun Trips(here: Whereabouts) = Column {
    SectionTabs(TripTab.entries, here.tripTab, { it.title }) { here.tripTab = it }
    when (here.tripTab) {
        TripTab.SAILED -> TripsRoute()
        TripTab.ROUTES -> RoutesRoute()
    }
}

/** Las solapas de una sección, arriba de todo. */
@Composable
private fun <T> SectionTabs(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) = Segmented(
    options = options,
    selected = selected,
    label = label,
    modifier = Modifier.padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 10.dp).widthIn(max = 420.dp).fillMaxWidth(),
    height = 50.dp,
    onSelect = onSelect,
)

private enum class BoatTab(val title: String) { EQUIPMENT("Equipos"), LOGS("Registros"), APP("App") }

/** El barco y lo que quedó guardado de él: cómo anda cada equipo, lo que mandaron y lo que le pasó a la app. */
@Composable
private fun Boat() = Column {
    var tab by rememberSaveable { mutableStateOf(BoatTab.EQUIPMENT) }
    SectionTabs(BoatTab.entries, tab, { it.title }) { tab = it }
    when (tab) {
        BoatTab.EQUIPMENT -> StatusRoute()
        BoatTab.LOGS -> InstrumentLogsRoute()
        BoatTab.APP -> AppLogRoute()
    }
}
