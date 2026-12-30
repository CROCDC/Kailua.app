package app.kailua.feature.instruments

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.BoatState
import app.kailua.core.domain.Measurement
import app.kailua.core.ui.AlertBox
import app.kailua.core.ui.EstimatedMark
import app.kailua.core.ui.LargeAngle
import app.kailua.core.ui.LargeReading
import app.kailua.core.ui.Level
import app.kailua.core.ui.LocalReadingLabelSize
import app.kailua.core.ui.NO_DATA
import app.kailua.core.ui.NumberStyle
import app.kailua.core.ui.WindDial
import app.kailua.core.ui.anemometerText
import app.kailua.core.ui.bearing
import app.kailua.core.ui.decimal
import app.kailua.core.ui.stale

/**
 * @param tripControls lo de la salida en curso, que vive en otro módulo: motor, velas, notas.
 *   Recibe si tiene lugar para mostrarse entero o si tiene que resumirse en una tira.
 */
@Composable
fun InstrumentsRoute(
    viewModel: InstrumentsViewModel = hiltViewModel(),
    tripControls: @Composable (roomy: Boolean) -> Unit = {},
) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    InstrumentsScreen(session, tripControls)
}

/**
 * Lo que se mira timoneando: el viento en el aro, la velocidad y el rumbo en grande, y abajo el
 * viento real. Se acomoda al lugar que tenga: pantalla completa o dividida, parada o acostada.
 */
@Composable
fun InstrumentsScreen(session: BoatSession, tripControls: @Composable (roomy: Boolean) -> Unit = {}) = Column(Modifier.fillMaxSize()) {
    val anemometer = session.anemometerText()
    if (anemometer.level == Level.BAD) {
        AlertBox(anemometer.title, anemometer.hint, Modifier.padding(horizontal = 12.dp).padding(bottom = 6.dp))
    }
    val boat = session.boat
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val tablet = maxWidth >= 600.dp && maxHeight >= 500.dp
        CompositionLocalProvider(LocalReadingLabelSize provides if (tablet) 20.sp else 16.sp) {
            when {
                // Media pantalla de un teléfono: lo que hace falta para timonear, y nada más.
                maxWidth < 600.dp && maxHeight < 420.dp -> Glance(boat)
                maxWidth > maxHeight && !tablet -> PhoneLandscape(boat, tripControls)
                maxWidth > maxHeight -> TabletLandscape(boat, tripControls)
                tablet -> Portrait(boat, corner = 46.sp, gap = 28.dp, tripControls = { tripControls(true) })
                else -> Portrait(boat, corner = 30.sp, gap = 16.dp, tripControls = { tripControls(false) })
            }
        }
    }
}

@Composable
private fun Glance(boat: BoatState) = Row(
    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 6.dp),
    horizontalArrangement = Arrangement.spacedBy(14.dp),
) {
    WindDial(boat, Modifier.weight(1.5f).fillMaxHeight())
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Speed(boat, Modifier.weight(1f), "SOG")
        Course(boat, Modifier.weight(1f), "COG")
    }
}

@Composable
private fun Portrait(boat: BoatState, corner: TextUnit, gap: Dp, tripControls: @Composable () -> Unit) = Column(Modifier.fillMaxSize()) {
    Dial(boat, corner, long = corner > 40.sp, Modifier.weight(4.6f).fillMaxWidth().padding(horizontal = gap - 2.dp))
    Row(Modifier.weight(2f).padding(horizontal = gap).padding(top = 10.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(gap)) {
        Speed(boat, Modifier.weight(1f))
        Course(boat, Modifier.weight(1f))
    }
    HorizontalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.outlineVariant)
    TrueWind(boat, Modifier.weight(1.45f).padding(horizontal = gap).padding(top = 8.dp, bottom = 6.dp))
    Box(Modifier.padding(horizontal = 12.dp).padding(bottom = 10.dp)) { tripControls() }
}

@Composable
private fun PhoneLandscape(boat: BoatState, tripControls: @Composable (Boolean) -> Unit) = Row(
    modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp).padding(bottom = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(16.dp),
) {
    Dial(boat, corner = 26.sp, long = false, Modifier.weight(1f).fillMaxHeight())
    Column(Modifier.weight(1.1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.weight(1.5f), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Speed(boat, Modifier.weight(1f))
            Course(boat, Modifier.weight(1f))
        }
        TrueWind(boat, Modifier.weight(1.2f))
        tripControls(false)
    }
}

@Composable
private fun TabletLandscape(boat: BoatState, tripControls: @Composable (Boolean) -> Unit) = Column(Modifier.fillMaxSize()) {
    Row(Modifier.weight(1f).padding(start = 16.dp, end = 24.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(36.dp)) {
        Dial(boat, corner = 46.sp, long = true, Modifier.weight(1f).fillMaxHeight())
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Speed(boat, Modifier.weight(2.2f))
            Course(boat, Modifier.weight(1.6f))
            HorizontalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.outlineVariant)
            TrueWind(boat, Modifier.weight(1.15f))
        }
    }
    Box(Modifier.padding(horizontal = 16.dp).padding(bottom = 10.dp)) { tripControls(true) }
}

/** El aro, con la racha y el promedio en las esquinas de abajo, que si no quedan vacías. */
@Composable
private fun Dial(boat: BoatState, corner: TextUnit, long: Boolean, modifier: Modifier) = Box(modifier) {
    WindDial(boat, Modifier.fillMaxSize())
    Corner(if (long) "Racha 2 min" else "Racha", boat.awsGust, boat, corner, Alignment.Start, Modifier.align(Alignment.BottomStart))
    Corner(if (long) "Promedio 1 min" else "Promedio", boat.awsMean, boat, corner, Alignment.End, Modifier.align(Alignment.BottomEnd))
}

@Composable
private fun Corner(
    label: String,
    measurement: Measurement<Double>?,
    boat: BoatState,
    size: TextUnit,
    alignment: Alignment.Horizontal,
    modifier: Modifier,
) = Column(modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = alignment) {
    val colors = MaterialTheme.colorScheme
    Text(
        text = measurement?.let { decimal(it.value) } ?: NO_DATA,
        color = if (measurement != null && boat.isStale(measurement)) colors.stale else colors.onSurface,
        style = NumberStyle,
        fontSize = size,
        maxLines = 1,
    )
    Text(label, color = colors.onSurfaceVariant, fontSize = LocalReadingLabelSize.current, maxLines = 1)
}

@Composable
private fun Speed(boat: BoatState, modifier: Modifier, label: String = "Velocidad · SOG") =
    LargeReading(label, boat.sog, boat, modifier, unit = "kn", format = ::decimal)

@Composable
private fun Course(boat: BoatState, modifier: Modifier, label: String = "Rumbo · COG") =
    LargeReading(label, boat.cog, boat, modifier, format = ::bearing)

/** Sale de una cuenta, no de un instrumento: todo el grupo va marcado una sola vez. */
@Composable
private fun TrueWind(boat: BoatState, modifier: Modifier) = Column(modifier) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Viento real", fontSize = LocalReadingLabelSize.current, style = MaterialTheme.typography.titleSmall)
        EstimatedMark()
    }
    Row(Modifier.weight(1f).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        LargeReading("Velocidad", boat.tws, boat, Modifier.weight(1.1f).fillMaxHeight(), unit = "kn", markEstimated = false, format = ::decimal)
        LargeAngle("Ángulo", boat.twa, boat, Modifier.weight(1f).fillMaxHeight())
        LargeReading("Dirección", boat.twd, boat, Modifier.weight(1f).fillMaxHeight(), markEstimated = false, format = ::bearing)
        LargeReading("VMG", boat.vmg, boat, Modifier.weight(1f).fillMaxHeight(), unit = "kn", markEstimated = false, format = ::decimal)
    }
}
