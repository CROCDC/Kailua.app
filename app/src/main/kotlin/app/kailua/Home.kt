package app.kailua

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kailua.core.domain.DataSource
import app.kailua.core.ui.SimulatedBanner
import app.kailua.feature.instruments.InstrumentsRoute
import app.kailua.feature.logs.LogsRoute
import app.kailua.feature.panel.PanelRoute
import app.kailua.feature.settings.SettingsRoute
import app.kailua.feature.status.StatusRoute
import app.kailua.feature.trips.TripsRoute
import app.kailua.feature.update.UpdateHost

/** Los módulos de la app. Sumar uno es agregar su entrada acá. */
private enum class Destination(val title: String, val content: @Composable () -> Unit) {
    INSTRUMENTS("Viento", { InstrumentsRoute() }),
    TRIPS("Salidas", { TripsRoute() }),
    PANEL("Panel", { PanelRoute() }),
    STATUS("Estado", { StatusRoute() }),
    LOGS("Registro", { LogsRoute() }),
    SETTINGS("Ajustes", { SettingsRoute() }),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Home(source: DataSource) = Surface(Modifier.fillMaxSize()) {
    var current by rememberSaveable { mutableStateOf(Destination.INSTRUMENTS) }
    Column(Modifier.safeDrawingPadding()) {
        SimulatedBanner(source) // arriba de todo y en todas las pantallas
        UpdateHost()
        PrimaryTabRow(selectedTabIndex = current.ordinal) {
            Destination.entries.forEach { destination ->
                Tab(
                    selected = destination == current,
                    onClick = { current = destination },
                ) {
                    Text(
                        text = destination.title,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 14.dp),
                        autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 18.sp, stepSize = 1.sp),
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                    )
                }
            }
        }
        Box(Modifier.padding(top = 16.dp)) { current.content() }
    }
}
