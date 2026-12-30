package app.kailua.feature.status

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.LinkStatus
import app.kailua.core.domain.BoatState
import app.kailua.core.ui.ReadingRow
import app.kailua.core.ui.anemometerText
import app.kailua.core.ui.bearing
import app.kailua.core.ui.color
import app.kailua.core.ui.coordinates
import app.kailua.core.ui.decimal
import app.kailua.core.ui.knots
import app.kailua.core.ui.linkHint
import app.kailua.core.ui.linkTitle
import app.kailua.core.ui.sideAngle
import java.time.format.DateTimeFormatter

@Composable
fun StatusRoute(viewModel: StatusViewModel = hiltViewModel()) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    StatusScreen(session, viewModel::connect, viewModel::disconnect)
}

@Composable
fun StatusScreen(session: BoatSession, onConnect: () -> Unit, onDisconnect: () -> Unit) {
    val boat = session.boat
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Adaptive(320.dp),
        modifier = Modifier.padding(horizontal = 16.dp).testTag("estado"),
        verticalItemSpacing = 16.dp,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { LinkCard(session, onConnect, onDisconnect) }
        item { AnemometerCard(session) }
        item { WindCard(boat) }
        item { GpsCard(boat) }
        item { TrueWindCard(boat) }
        item { AirCard(boat) }
        item { AisCard(session) }
        item { DiagnosticsCard(session) }
    }
}

@Composable
private fun LinkCard(session: BoatSession, onConnect: () -> Unit, onDisconnect: () -> Unit) = Card("Conexión") {
    Text(session.linkTitle(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
    session.linkHint()?.let { Text(it) }
    if (session.link == LinkStatus.DISCONNECTED) {
        Button(onClick = onConnect, modifier = Modifier.fillMaxWidth()) { Text("Conectar") }
    } else {
        OutlinedButton(onClick = onDisconnect, modifier = Modifier.fillMaxWidth()) { Text("Desconectar") }
    }
}

@Composable
private fun AnemometerCard(session: BoatSession) {
    val check = session.diagnostics.anemometer
    val text = session.anemometerText()
    val color = text.level.color()
    Card("Anemómetro", color) {
        Text(text.title, color = color, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(text.hint)
        Check("Llega el viento", check.windArrived)
        Check(
            "Mide la velocidad" + (check.maxKnots?.takeIf { it > 0 }?.let { " (máximo ${knots(it)})" } ?: ""),
            check.speedMeasured,
        )
        Check("Cambia la dirección", check.directionMoved)
    }
}

@Composable
private fun WindCard(boat: BoatState) = Card("Viento aparente") {
    ReadingRow("Velocidad", boat.aws, boat, format = ::knots)
    ReadingRow("Ángulo", boat.awa, boat, format = ::sideAngle)
    ReadingRow("Promedio 1 min", boat.awsMean, boat, format = ::knots)
    ReadingRow("Racha 2 min", boat.awsGust, boat, format = ::knots)
}

@Composable
private fun GpsCard(boat: BoatState) = Card("GPS") {
    ReadingRow("SOG", boat.sog, boat, format = ::knots)
    ReadingRow("COG", boat.cog, boat, format = ::bearing)
    ReadingRow("Hora UTC", boat.gpsTimeUtc, boat) { it.format(CLOCK) }
    boat.position?.let { Text(coordinates(it.value), style = MaterialTheme.typography.titleMedium) }
}

@Composable
private fun TrueWindCard(boat: BoatState) = Card("Viento real estimado") {
    ReadingRow("Velocidad", boat.tws, boat, format = ::knots)
    ReadingRow("Ángulo", boat.twa, boat, format = ::sideAngle)
    ReadingRow("Dirección", boat.twd, boat, format = ::bearing)
    ReadingRow("VMG", boat.vmg, boat, format = ::knots)
    Text("Sale del SOG y el COG, que incluyen la corriente.", style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun AirCard(boat: BoatState) = Card("Aire") {
    ReadingRow("Temperatura", boat.temperatureC, boat) { "${decimal(it)} °C" }
    ReadingRow("Humedad", boat.humidityPercent, boat) { "${decimal(it)} %" }
    ReadingRow("Presión", boat.pressureHpa, boat) { "${decimal(it)} hPa" }
}

@Composable
private fun AisCard(session: BoatSession) = Card("AIS") {
    val ais = session.diagnostics.ais
    Figure("Barcos recibidos", "${ais.heard}")
    if (ais.heard > 0) {
        Text("${ais.heardLately(session.nowMs)} en los últimos 10 minutos")
    } else {
        Text("Todavía no llegó ninguno.")
    }
    Figure("Veces que emitió", "${ais.transmissions}")
    val last = ais.lastTransmission
    when {
        last != null -> {
            Text("Última: hace ${age(session.nowMs - last.atMs)}, canal ${last.channel}")
            Text(coordinates(last.position), style = MaterialTheme.typography.titleMedium)
        }
        ais.ownReports > 0 -> Text("El AIS informó tu posición ${times(ais.ownReports)}, pero sin decir que haya salido por radio.")
        else -> Text("No llega el aviso de emisión (VDO): desde acá no se puede saber si emite.")
    }
    Text("Desde que se abrió esta conexión.", style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun Figure(label: String, value: String) = Row(
    modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
    horizontalArrangement = Arrangement.SpaceBetween,
) {
    Text(label, style = MaterialTheme.typography.titleMedium)
    Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
}

private fun times(count: Int) = if (count == 1) "1 vez" else "$count veces"

private fun age(ms: Long): String = if (ms < 120_000) "${ms / 1000} s" else "${ms / 60_000} min"

@Composable
private fun DiagnosticsCard(session: BoatSession) = Card("Qué llega") {
    val diagnostics = session.diagnostics
    val rates = diagnostics.ratesAt(session.nowMs)
    if (rates.isEmpty()) Text("Nada todavía.")
    rates.forEach { (type, perSecond) -> Text("$type  ${decimal(perSecond)} por segundo") }
    diagnostics.gpsStepMs?.let { Text("Paso del GPS: ${seconds(it.first)} a ${seconds(it.last)} s") }
    Text("Descartadas: ${diagnostics.badChecksums} con checksum malo, ${diagnostics.garbage} ilegibles")
    Text(
        if (diagnostics.drops.isEmpty()) {
            "Sin cortes"
        } else {
            "Cortes: " + diagnostics.drops.entries.joinToString { (cause, count) -> "$count × ${cause.label}" }
        },
    )
}

@Composable
private fun Card(title: String, border: Color = MaterialTheme.colorScheme.outline, content: @Composable ColumnScope.() -> Unit) =
    Column(
        modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth().border(2.dp, border).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        content()
    }

@Composable
private fun Check(label: String, done: Boolean) = Text((if (done) "✓ " else "–  ") + label)

private fun seconds(ms: Long) = decimal(ms / 1000.0)

private val CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss")
