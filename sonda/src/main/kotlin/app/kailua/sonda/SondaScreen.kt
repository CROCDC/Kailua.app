package app.kailua.sonda

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

const val DEFAULT_HOST = "192.168.4.1"
const val DEFAULT_PORT = "10110"
private const val VISIBLE_EVENTS = 20

@Composable
fun SondaTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = lightColorScheme(
        primary = Color.Black,
        onPrimary = Color.White,
        background = Color.White,
        surface = Color.White,
        onBackground = Color.Black,
        onSurface = Color.Black,
        onSurfaceVariant = Color.Black,
        error = Color(0xFFB71C1C),
    ),
    content = content,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SondaScreen(
    state: ProbeState,
    canOverlay: Boolean,
    onGrantOverlay: () -> Unit,
    onStart: (host: String, port: Int) -> Unit,
    onStop: () -> Unit,
    onMark: () -> Unit,
    onShare: () -> Unit,
) = SondaTheme {
    var host by rememberSaveable { mutableStateOf(DEFAULT_HOST) }
    var port by rememberSaveable { mutableStateOf(DEFAULT_PORT) }
    val validPort = port.toIntOrNull()?.takeIf { it in 1..65535 }

    Surface(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Sonda Kailua", style = MaterialTheme.typography.headlineMedium)

            if (!canOverlay) {
                Text("Falta el permiso «Mostrar sobre otras apps»: sin él no hay panel.", color = MaterialTheme.colorScheme.error)
                Button(onClick = onGrantOverlay, modifier = Modifier.fillMaxWidth()) { Text("Dar el permiso") }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it.trim() },
                    label = { Text("Host") },
                    enabled = !state.running,
                    singleLine = true,
                )
                OutlinedTextField(
                    value = port,
                    onValueChange = { port = it.trim() },
                    label = { Text("Puerto") },
                    enabled = !state.running,
                    isError = validPort == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.running) {
                    Button(onClick = onStop) { Text("Terminar") }
                    OutlinedButton(onClick = onMark) { Text("Nueva fase") }
                } else {
                    Button(
                        onClick = { validPort?.let { onStart(host, it) } },
                        enabled = validPort != null && host.isNotBlank(),
                    ) { Text("Empezar") }
                }
                if (state.phases.isNotEmpty()) {
                    OutlinedButton(onClick = onShare) { Text("Compartir") }
                }
            }

            Status(state)
            Results(state)
        }
    }
}

@Composable
private fun Status(state: ProbeState) {
    Text(state.status.label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    if (state.status == LinkStatus.RETRYING) {
        state.lastDrop?.let { Text("Último corte: ${it.label}", color = MaterialTheme.colorScheme.error) }
    }
    if (state.windMissing) {
        Text("Sin viento: revisá la red (KC2W) o el anemómetro", color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun Results(state: ProbeState) {
    state.phases.forEachIndexed { index, phase ->
        val end = state.phases.getOrNull(index + 1)?.startedMs ?: state.nowMs
        Column {
            Text("Fase ${phase.number} · ${clock(end - phase.startedMs)}", fontWeight = FontWeight.Bold)
            Text(phase.summary(end))
            phase.details(end).forEach { Text(it) }
        }
    }
    if (state.log.isNotEmpty()) {
        Text("Eventos", fontWeight = FontWeight.Bold)
        state.log.takeLast(VISIBLE_EVENTS).asReversed().forEach {
            Text("+${clock(it.atMs - state.startedMs)}  ${it.text}")
        }
    }
}
