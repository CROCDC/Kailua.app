package app.kailua.feature.instruments

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.BoatState
import app.kailua.core.domain.LinkStatus
import app.kailua.core.ui.LargeReading
import app.kailua.core.ui.Level
import app.kailua.core.ui.WindRose
import app.kailua.core.ui.anemometerText
import app.kailua.core.ui.bearing
import app.kailua.core.ui.color
import app.kailua.core.ui.decimal
import app.kailua.core.ui.knots
import app.kailua.core.ui.linkTitle
import app.kailua.core.ui.sideAngle

@Composable
fun InstrumentsRoute(viewModel: InstrumentsViewModel = hiltViewModel()) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    InstrumentsScreen(session)
}

/** Se acomoda al lugar que tenga: pantalla completa o dividida, parada o acostada. */
@Composable
fun InstrumentsScreen(session: BoatSession) = Column(
    modifier = Modifier.fillMaxSize().keepScreenOn().padding(horizontal = 16.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    StatusLine(session)
    val boat = session.boat
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(bottom = 8.dp)) {
        when {
            // Media pantalla de un teléfono: lo que hace falta para timonear, y nada más.
            maxWidth < 600.dp && maxHeight < 420.dp -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WindRose(boat, Modifier.weight(1f).fillMaxHeight())
                Column(Modifier.weight(1f)) {
                    ApparentSpeed(boat, Modifier.weight(3f))
                    ApparentAngle(boat, Modifier.weight(2f))
                    BoatSpeed(boat, Modifier.weight(3f))
                }
            }
            maxWidth > maxHeight -> Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                WindRose(boat, Modifier.weight(5f).fillMaxHeight())
                Column(Modifier.weight(6f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MainReadings(boat, Modifier.weight(1f))
                    HorizontalDivider()
                    OtherReadings(boat, columns = 2, Modifier.weight(1.4f))
                }
            }
            else -> {
                val columns = if (maxWidth < 600.dp) 2 else 4
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MainReadings(boat, Modifier.weight(2f))
                    WindRose(boat, Modifier.weight(4f).fillMaxWidth())
                    HorizontalDivider()
                    OtherReadings(boat, columns, Modifier.weight(if (columns == 2) 3f else 1.6f))
                }
            }
        }
    }
}

/** Conexión y grabación, siempre a la vista. Si falta el viento, dice qué revisar. */
@Composable
private fun StatusLine(session: BoatSession) = Column {
    val recording = if (session.recording != null) " · Grabando" else " · Sin grabar"
    val linked = session.link == LinkStatus.CONNECTED
    Text(
        text = session.linkTitle() + recording,
        color = if (linked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
    )
    val anemometer = session.anemometerText()
    if (anemometer.level == Level.BAD) {
        Text("${anemometer.title}. ${anemometer.hint}", color = Level.BAD.color(), fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun MainReadings(boat: BoatState, modifier: Modifier) =
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        ApparentSpeed(boat, Modifier.weight(1f).fillMaxHeight())
        VerticalDivider(thickness = 2.dp) // sin ella, los dos números se leen como uno
        BoatSpeed(boat, Modifier.weight(1f).fillMaxHeight())
    }

@Composable
private fun ApparentSpeed(boat: BoatState, modifier: Modifier) =
    LargeReading("Viento aparente, kn", boat.aws, boat, modifier, ::decimal)

@Composable
private fun BoatSpeed(boat: BoatState, modifier: Modifier) = LargeReading("SOG, kn", boat.sog, boat, modifier, ::decimal)

@Composable
private fun ApparentAngle(boat: BoatState, modifier: Modifier) =
    LargeReading("Ángulo aparente", boat.awa, boat, modifier, ::sideAngle)

@Composable
private fun OtherReadings(boat: BoatState, columns: Int, modifier: Modifier) {
    val cells = listOf<@Composable (Modifier) -> Unit>(
        { ApparentAngle(boat, it) },
        { LargeReading("COG", boat.cog, boat, it, ::bearing) },
        { LargeReading("Racha 2 min", boat.awsGust, boat, it, ::knots) },
        { LargeReading("Promedio 1 min", boat.awsMean, boat, it, ::knots) },
        { LargeReading("Viento real", boat.tws, boat, it, ::knots) },
        { LargeReading("Ángulo real", boat.twa, boat, it, ::sideAngle) },
        { LargeReading("Dirección real", boat.twd, boat, it, ::bearing) },
        { LargeReading("VMG", boat.vmg, boat, it, ::knots) },
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        cells.chunked(columns).forEach { row ->
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { cell -> cell(Modifier.weight(1f).fillMaxHeight()) }
            }
        }
    }
}
