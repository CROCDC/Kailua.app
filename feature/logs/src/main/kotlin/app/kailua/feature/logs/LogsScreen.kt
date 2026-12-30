package app.kailua.feature.logs

import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.LinkStatus
import app.kailua.core.domain.RawLine
import app.kailua.core.domain.logs.LogFile
import app.kailua.core.domain.DataSource
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Lo que se puede hacer en el registro. */
data class LogsActions(
    val download: (LogFile) -> Unit = {},
    val share: (LogFile) -> Unit = {},
    val delete: (LogFile) -> Unit = {},
    val replay: (LogFile) -> Unit = {},
    val stopReplay: () -> Unit = {},
    val import: () -> Unit = {},
)

private enum class LogKind(val title: String) { INSTRUMENTS("Instrumentos"), APP("App") }

/** Lo que llegó del barco por un lado, y lo que le pasó a la app por el otro. */
@Composable
fun LogsRoute() {
    var kind by rememberSaveable { mutableStateOf(LogKind.INSTRUMENTS) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            LogKind.entries.forEach {
                SegmentedButton(
                    selected = it == kind,
                    onClick = { kind = it },
                    shape = SegmentedButtonDefaults.itemShape(it.ordinal, LogKind.entries.size),
                ) { Text(it.title, Modifier.padding(vertical = 8.dp), fontWeight = FontWeight.Bold) }
            }
        }
        when (kind) {
            LogKind.INSTRUMENTS -> InstrumentLogsRoute()
            LogKind.APP -> AppLogRoute()
        }
    }
}

@Composable
fun InstrumentLogsRoute(viewModel: LogsViewModel = hiltViewModel()) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(OpenDocument()) { uri -> uri?.let { viewModel.import(it.toString()) } }
    // Al entrar, y cada vez que empieza o termina una grabación.
    LaunchedEffect(session.recording) { viewModel.refresh() }
    LogsScreen(
        session = session,
        logs = state,
        actions = LogsActions(
            download = viewModel::download,
            share = { context.shareLog(viewModel.shareUri(it), it.mimeType) },
            delete = viewModel::delete,
            replay = viewModel::replay,
            stopReplay = viewModel::stopReplay,
            import = { picker.launch(arrayOf("*/*")) },
        ),
    )
}

internal fun Context.shareLog(uri: String, type: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType(type)
        .putExtra(Intent.EXTRA_STREAM, uri.toUri())
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    startActivity(Intent.createChooser(send, "Compartir el registro"))
}

@Composable
fun LogsScreen(session: BoatSession, logs: LogsState, actions: LogsActions) = BoxWithConstraints(
    Modifier.fillMaxSize().padding(horizontal = 16.dp),
) {
    if (maxWidth > maxHeight) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LiveLines(session.lines, Modifier.weight(1f))
            SavedLogs(session, logs, actions, Modifier.weight(1f))
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            LiveLines(session.lines, Modifier.weight(1f))
            SavedLogs(session, logs, actions, Modifier.weight(1f))
        }
    }
}

@Composable
private fun LiveLines(lines: List<RawLine>, modifier: Modifier) = Column(modifier) {
    var paused by remember { mutableStateOf<List<RawLine>?>(null) }
    val shown = paused ?: lines
    OutlinedButton(onClick = { paused = if (paused == null) lines else null }, enabled = shown.isNotEmpty()) {
        Text(if (paused == null) "Pausar" else "Seguir en vivo")
    }
    // Al revés y sin claves: la última queda abajo y la lista la sigue sola.
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .border(1.dp, MaterialTheme.colorScheme.outline)
            .padding(8.dp)
            .testTag("en vivo"),
        reverseLayout = true,
    ) {
        items(shown.asReversed()) { line ->
            Text("${SCREEN_TIME.format(line.time)}  ${line.text}", fontFamily = FontFamily.Monospace, fontSize = 13.sp)
        }
        if (shown.isEmpty()) item { Text("Acá se ve lo que llega, línea por línea, al conectar.") }
    }
}

@Composable
private fun SavedLogs(session: BoatSession, logs: LogsState, actions: LogsActions, modifier: Modifier) {
    var deleting by remember { mutableStateOf<LogFile?>(null) }
    LazyColumn(
        modifier = modifier.fillMaxWidth().testTag("guardados"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Guardados en el equipo", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            logs.message?.let { Text(it) }
            if (logs.files.isEmpty()) Text("Todavía no hay registros. En cada conexión al gateway se graba una planilla (datos) y todo lo que llegó (nmea).")
            OutlinedButton(onClick = actions.import) { Text("Importar un registro") }
            if (session.source == DataSource.REPLAY && session.link != LinkStatus.DISCONNECTED) {
                Button(onClick = actions.stopReplay) { Text("Cortar la reproducción") }
            }
        }
        items(logs.files, key = { it.name }) { log ->
            SavedLog(log, isRecording = log.name in session.recording, actions, onDelete = { deleting = log })
        }
    }
    deleting?.let { DeleteDialog(it, actions.delete, onClose = { deleting = null }) }
}

@Composable
internal fun DeleteDialog(log: LogFile, onDelete: (LogFile) -> Unit, onClose: () -> Unit) = AlertDialog(
    onDismissRequest = onClose,
    title = { Text("¿Borrar este registro?") },
    text = { Text("${log.name}\nNo se puede recuperar. Si lo descargaste, esa copia queda.") },
    confirmButton = {
        TextButton(onClick = {
            onClose()
            onDelete(log)
        }) { Text("Borrarlo") }
    },
    dismissButton = { TextButton(onClick = onClose) { Text("Cancelar") } },
)

/** El que se está grabando se puede descargar, pero no borrar ni reproducir. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SavedLog(log: LogFile, isRecording: Boolean, actions: LogsActions, onDelete: () -> Unit) = Column {
    val size = Formatter.formatShortFileSize(LocalContext.current, log.bytes)
    Text(log.name, fontWeight = FontWeight.Bold)
    Text(if (isRecording) "$size · grabando" else size)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { actions.download(log) }) { Text("Descargar") }
        OutlinedButton(onClick = { actions.share(log) }) { Text("Compartir") }
        if (!isRecording) {
            if (!log.isTrack) OutlinedButton(onClick = { actions.replay(log) }) { Text("Reproducir") }
            OutlinedButton(onClick = onDelete) { Text("Borrar") }
        }
    }
}

private val SCREEN_TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS").withZone(ZoneId.systemDefault())
