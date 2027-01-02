package app.kailua.feature.status

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.LinkStatus
import app.kailua.core.ui.AlertBox
import app.kailua.core.ui.BigButton
import app.kailua.core.ui.KailuaIcons
import app.kailua.core.ui.Level
import app.kailua.core.ui.LevelBadge
import app.kailua.core.ui.ListRow
import app.kailua.core.ui.ReadingRow
import app.kailua.core.ui.ValueRow
import app.kailua.core.ui.anemometerText
import app.kailua.core.ui.bearing
import app.kailua.core.ui.coordinates
import app.kailua.core.ui.decimal
import app.kailua.core.ui.duration
import app.kailua.core.ui.failsToRecord
import app.kailua.core.ui.knots
import app.kailua.core.ui.linkHint
import app.kailua.core.ui.linkTitle
import app.kailua.core.ui.sideAngle
import java.time.format.DateTimeFormatter

@Composable
fun StatusRoute(viewModel: StatusViewModel = hiltViewModel(), onTurnOff: () -> Unit) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    StatusScreen(session, viewModel::connect, viewModel::disconnect, onTurnOff)
}

/** Cada equipo del barco, y lo que se calcula de ellos. */
private enum class Equipment(val title: String, val icon: ImageVector) {
    GATEWAY("Gateway", KailuaIcons.Wifi),
    RECORDING("Grabación", KailuaIcons.Record),
    ANEMOMETER("Anemómetro", KailuaIcons.Wind),
    GPS("GPS", KailuaIcons.Satellite),
    TRUE_WIND("Viento real estimado", KailuaIcons.Compass),
    AIR("Aire", KailuaIcons.Thermometer),
    AIS("AIS", KailuaIcons.RadioTower),
}

/** Lo que dice el renglón de un equipo. @property level null si no hay nada que pueda andar mal. */
private data class Summary(val text: String, val level: Level?)

/** Con lugar a lo ancho, el detalle del equipo elegido se ve al lado de la lista. */
private val TWO_PANES = 840.dp

/**
 * El barco de un vistazo: un renglón por equipo, con un tilde si anda o un aviso si hay que mirarlo.
 * Tocar uno muestra su detalle: ahí mismo en el teléfono, al lado en la tablet.
 *
 * @param onTurnOff apagar la app entera. Desconectar, en cambio, la deja abierta.
 */
@Composable
fun StatusScreen(
    session: BoatSession,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onTurnOff: () -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    var chosen by rememberSaveable { mutableStateOf<Equipment?>(null) }
    val twoPanes = maxWidth >= TWO_PANES
    // En la tablet siempre hay uno a la vista: el primero que tenga un problema, o el gateway.
    val shown = chosen ?: Equipment.entries.firstOrNull { session.summary(it).level in PROBLEMS }.takeIf { twoPanes } ?: Equipment.GATEWAY.takeIf { twoPanes }
    val list: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(bottom = 16.dp).testTag("estado")) {
            Equipment.entries.forEach { equipment ->
                val summary = session.summary(equipment)
                ListRow(
                    title = equipment.title,
                    subtitle = summary.text,
                    icon = equipment.icon,
                    selected = equipment == shown,
                    trailing = {
                        summary.level?.let { LevelBadge(it) }
                        if (!twoPanes) {
                            val arrow = if (equipment == shown) KailuaIcons.ChevronUp else KailuaIcons.ChevronDown
                            Icon(arrow, contentDescription = null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                ) { chosen = equipment.takeUnless { !twoPanes && it == shown } }
                if (equipment == Equipment.GATEWAY) {
                    // Arriba de todo, y no en el detalle: se llega sin buscarlo.
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (session.link == LinkStatus.DISCONNECTED) {
                            BigButton("Conectar", selected = true, Modifier.weight(1f), onClick = onConnect)
                        } else {
                            BigButton("Desconectar", selected = false, Modifier.weight(1f), onClick = onDisconnect)
                        }
                        BigButton("Apagar", selected = false, Modifier.weight(1f), KailuaIcons.Power, onClick = onTurnOff)
                    }
                }
                if (!twoPanes && equipment == shown) {
                    Column(Modifier.padding(horizontal = 8.dp).padding(top = 4.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Detail(equipment, session)
                    }
                }
            }
        }
    }
    if (!twoPanes) {
        list(Modifier.fillMaxSize())
    } else {
        Row {
            list(Modifier.width(440.dp))
            Box(Modifier.width(2.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                shown?.let {
                    Text(it.title, Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.headlineMedium)
                    Detail(it, session)
                }
            }
        }
    }
}

private val PROBLEMS = setOf(Level.PARTIAL, Level.BAD)

private fun BoatSession.summary(equipment: Equipment): Summary = when (equipment) {
    Equipment.GATEWAY -> when {
        link == LinkStatus.CONNECTED && source == DataSource.LIVE ->
            Summary(if (diagnostics.drops.isEmpty()) "Conectado, sin cortes" else "Conectado, con cortes", Level.GOOD)
        link == LinkStatus.DISCONNECTED || source != DataSource.LIVE -> Summary(linkTitle(), Level.UNKNOWN)
        else -> Summary(linkTitle(), Level.PARTIAL)
    }
    Equipment.RECORDING -> when {
        isRecording -> Summary("Todo, segundo a segundo", Level.GOOD)
        failsToRecord -> Summary("No se está grabando", Level.BAD)
        source != DataSource.LIVE -> Summary("Lo simulado no se graba", Level.UNKNOWN)
        else -> Summary("Empieza al conectar", Level.UNKNOWN)
    }
    Equipment.ANEMOMETER -> anemometerText().let { Summary(it.title, it.level) }
    Equipment.GPS -> boat.sog?.let { sog ->
        Summary(listOfNotNull(knots(sog.value), boat.cog?.let { "rumbo ${bearing(it.value)}" }).joinToString(" · "), Level.GOOD)
    } ?: Summary(if (boat.position != null) "Con posición" else "Sin datos", if (boat.position != null) Level.GOOD else Level.UNKNOWN)
    Equipment.TRUE_WIND -> Summary(
        text = boat.tws?.let { tws -> listOfNotNull(knots(tws.value), boat.twd?.let { "del ${bearing(it.value)}" }).joinToString(" ") } ?: "Sin datos",
        level = null,
    )
    Equipment.AIR -> listOfNotNull(
        boat.temperatureC?.let { "${decimal(it.value)} °C" },
        boat.humidityPercent?.let { "${decimal(it.value)} %" },
        boat.pressureHpa?.let { "${decimal(it.value)} hPa" },
    ).let { Summary(it.joinToString(" · ").ifEmpty { "Sin datos" }, if (it.isEmpty()) Level.UNKNOWN else Level.GOOD) }
    Equipment.AIS -> diagnostics.ais.let { ais ->
        val parts = listOfNotNull(
            "${ais.heardLately(nowMs)} en 10 min".takeIf { ais.heard > 0 },
            ais.lastTransmission?.let { "emitió hace ${duration(nowMs - it.atMs)}" },
        )
        Summary(parts.joinToString(" · ").ifEmpty { "Todavía no llegó ninguno" }, if (parts.isEmpty()) Level.UNKNOWN else Level.GOOD)
    }
}

@Composable
private fun ColumnScope.Detail(equipment: Equipment, session: BoatSession) {
    val boat = session.boat
    when (equipment) {
        Equipment.GATEWAY -> GatewayDetail(session)
        Equipment.RECORDING -> RecordingDetail(session)
        Equipment.ANEMOMETER -> AnemometerDetail(session)
        Equipment.GPS -> {
            ReadingRow("SOG", boat.sog, boat, format = ::knots)
            ReadingRow("COG", boat.cog, boat, format = ::bearing)
            ReadingRow("Hora UTC", boat.gpsTimeUtc, boat) { it.format(CLOCK) }
            ReadingRow("Posición", boat.position, boat, format = ::coordinates)
            session.diagnostics.gpsStepMs?.let { ValueRow("Paso del GPS", "${seconds(it.first)} a ${seconds(it.last)} s") }
        }
        Equipment.TRUE_WIND -> {
            ReadingRow("Velocidad", boat.tws, boat, format = ::knots)
            ReadingRow("Ángulo", boat.twa, boat, format = ::sideAngle)
            ReadingRow("Dirección", boat.twd, boat, format = ::bearing)
            ReadingRow("VMG", boat.vmg, boat, format = ::knots)
            Note("Sale del SOG y el COG, que incluyen la corriente.")
        }
        Equipment.AIR -> {
            ReadingRow("Temperatura", boat.temperatureC, boat) { "${decimal(it)} °C" }
            ReadingRow("Humedad", boat.humidityPercent, boat) { "${decimal(it)} %" }
            ReadingRow("Presión", boat.pressureHpa, boat) { "${decimal(it)} hPa" }
        }
        Equipment.AIS -> AisDetail(session)
    }
}

@Composable
private fun GatewayDetail(session: BoatSession) {
    val diagnostics = session.diagnostics
    Text(session.linkTitle(), style = MaterialTheme.typography.titleLarge)
    session.linkHint()?.let { Text(it) }
    val rates = diagnostics.ratesAt(session.nowMs)
    Text("Qué llega", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall)
    if (rates.isEmpty()) Text("Nada todavía.")
    rates.forEach { (type, perSecond) -> ValueRow(type, "${decimal(perSecond)} por segundo") }
    ValueRow("Con checksum malo", "${diagnostics.badChecksums}")
    ValueRow("Ilegibles", "${diagnostics.garbage}")
    Note(
        if (diagnostics.drops.isEmpty()) {
            "Sin cortes"
        } else {
            "Cortes: " + diagnostics.drops.entries.joinToString { (cause, count) -> "$count × ${cause.label}" }
        },
    )
}

@Composable
private fun RecordingDetail(session: BoatSession) {
    when {
        session.failsToRecord -> AlertBox("No se está grabando", "¿Queda lugar en el equipo?")
        session.isRecording -> {
            Text("En cada conexión se guardan una planilla, con un renglón por segundo, y todo lo que mandó el gateway.")
            session.recording.sorted().forEach { Text(it, style = MaterialTheme.typography.titleSmall) }
        }
        else -> Text("Con datos del barco se graba siempre, sin pedirlo. Lo simulado y lo reproducido no se graba.")
    }
}

@Composable
private fun AnemometerDetail(session: BoatSession) {
    val check = session.diagnostics.anemometer
    val text = session.anemometerText()
    val boat = session.boat
    if (text.level in PROBLEMS) AlertBox(text.title, text.hint) else Text(text.hint)
    ValueRow("Llega el viento", done(check.windArrived))
    ValueRow("Mide la velocidad", check.maxKnots?.takeIf { check.speedMeasured && it > 0 }?.let { "máximo ${knots(it)}" } ?: done(check.speedMeasured))
    ValueRow("Cambia la dirección", done(check.directionMoved))
    Text("Viento aparente", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall)
    ReadingRow("Velocidad", boat.aws, boat, format = ::knots)
    ReadingRow("Ángulo", boat.awa, boat, format = ::sideAngle)
    ReadingRow("Promedio 1 min", boat.awsMean, boat, format = ::knots)
    ReadingRow("Racha 2 min", boat.awsGust, boat, format = ::knots)
}

@Composable
private fun AisDetail(session: BoatSession) {
    val ais = session.diagnostics.ais
    ValueRow("Barcos recibidos", "${ais.heard}")
    if (ais.heard > 0) ValueRow("En los últimos 10 minutos", "${ais.heardLately(session.nowMs)}")
    ValueRow("Veces que emitió", "${ais.transmissions}")
    val last = ais.lastTransmission
    when {
        last != null -> {
            ValueRow("Última emisión", "hace ${duration(session.nowMs - last.atMs)}, canal ${last.channel}")
            ValueRow("Desde", coordinates(last.position))
        }
        ais.ownReports > 0 -> Text("El AIS informó tu posición ${times(ais.ownReports)}, pero sin decir que haya salido por radio.")
        else -> Text("No llega el aviso de emisión (VDO): desde acá no se puede saber si emite.")
    }
    Note("Desde que se abrió esta conexión.")
}

@Composable
private fun Note(text: String) =
    Text(text, Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)

private fun done(done: Boolean) = if (done) "sí" else "todavía no"

private fun times(count: Int) = if (count == 1) "1 vez" else "$count veces"

private fun seconds(ms: Long) = decimal(ms / 1000.0)

private val CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss")
