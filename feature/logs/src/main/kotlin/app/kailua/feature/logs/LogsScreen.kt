package app.kailua.feature.logs

import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.LinkStatus
import app.kailua.core.domain.RawLine
import app.kailua.core.domain.logs.LogFile
import app.kailua.core.ui.BigButton
import app.kailua.core.ui.KailuaDialog
import app.kailua.core.ui.KailuaIcons
import app.kailua.core.ui.QuietButton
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

/** Lo que llegó del barco. Lo que le pasó a la app va aparte: [AppLogRoute]. */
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

/** Los guardados primero, que es a lo que se viene; lo que llega en vivo, abajo o al lado. */
@Composable
fun LogsScreen(session: BoatSession, logs: LogsState, actions: LogsActions) = BoxWithConstraints(
    Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(bottom = 12.dp),
) {
    if (maxWidth > maxHeight) {
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            SavedLogs(session, logs, actions, Modifier.weight(1f))
            LiveLines(session.lines, Modifier.weight(1f))
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SavedLogs(session, logs, actions, Modifier.weight(1.5f))
            LiveLines(session.lines, Modifier.weight(1f))
        }
    }
}

@Composable
private fun LiveLines(lines: List<RawLine>, modifier: Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
    var paused by remember { mutableStateOf<List<RawLine>?>(null) }
    val shown = paused ?: lines
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("En vivo", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        QuietButton(
            text = if (paused == null) "Pausar" else "Seguir en vivo",
            icon = if (paused == null) KailuaIcons.Pause else KailuaIcons.Play,
            enabled = shown.isNotEmpty(),
        ) { paused = if (paused == null) lines else null }
    }
    // Al revés y sin claves: la última queda abajo y la lista la sigue sola.
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(12.dp))
            .padding(10.dp)
            .testTag("en vivo"),
        reverseLayout = true,
    ) {
        items(shown.asReversed()) { line -> Text("${SCREEN_TIME.format(line.time)}  ${line.text}", style = Raw) }
        if (shown.isEmpty()) item { Text("Acá se ve lo que llega, línea por línea, al conectar.") }
    }
}

/** Lo crudo va en letra de máquina: las columnas de una frase NMEA se reconocen por su lugar. */
internal val Raw
    @Composable get() = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 18.sp)

@Composable
private fun SavedLogs(session: BoatSession, logs: LogsState, actions: LogsActions, modifier: Modifier) {
    var deleting by remember { mutableStateOf<LogFile?>(null) }
    LazyColumn(
        modifier = modifier.fillMaxWidth().testTag("guardados"),
        contentPadding = PaddingValues(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Guardados", style = MaterialTheme.typography.titleLarge, maxLines = 1, softWrap = false)
                    Spacer(Modifier.weight(1f).widthIn(min = 12.dp))
                    QuietButton("Importar un registro", icon = KailuaIcons.Upload, onClick = actions.import)
                }
                logs.message?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
                if (logs.files.isEmpty()) {
                    Text("Todavía no hay registros. En cada conexión al gateway se graba una planilla (datos) y todo lo que llegó (nmea).")
                }
                if (session.source == DataSource.REPLAY && session.link != LinkStatus.DISCONNECTED) {
                    BigButton("Cortar la reproducción", selected = true, Modifier.fillMaxWidth(), KailuaIcons.Close, onClick = actions.stopReplay)
                }
            }
        }
        items(logs.files, key = { it.name }) { log ->
            SavedLog(log, isRecording = log.name in session.recording, actions, onDelete = { deleting = log })
        }
    }
    deleting?.let { DeleteDialog(it, actions.delete, onClose = { deleting = null }) }
}

@Composable
internal fun DeleteDialog(log: LogFile, onDelete: (LogFile) -> Unit, onClose: () -> Unit) = KailuaDialog(
    title = "¿Borrar este registro?",
    text = "${log.name}\nNo se puede recuperar. Si lo descargaste, esa copia queda.",
    confirm = "Borrarlo",
    dismiss = "Cancelar",
    onConfirm = {
        onClose()
        onDelete(log)
    },
    onDismiss = onClose,
    confirmIcon = KailuaIcons.Trash,
)

/** El que se está grabando se puede descargar, pero no borrar ni reproducir. */
@Composable
private fun SavedLog(log: LogFile, isRecording: Boolean, actions: LogsActions, onDelete: () -> Unit) = Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(16.dp),
    border = BorderStroke(2.dp, MaterialTheme.colorScheme.outlineVariant),
) {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val size = Formatter.formatShortFileSize(LocalContext.current, log.bytes)
        Column {
            Text(log.name, style = MaterialTheme.typography.titleMedium)
            Text(if (isRecording) "$size · grabando" else size, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton("Descargar", Modifier.weight(1f), KailuaIcons.Download) { actions.download(log) }
            QuietButton("Compartir", Modifier.weight(1f), KailuaIcons.Share) { actions.share(log) }
        }
        if (!isRecording) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!log.isTrack) QuietButton("Reproducir", Modifier.weight(1f), KailuaIcons.Play) { actions.replay(log) }
                QuietButton("Borrar", Modifier.weight(1f), KailuaIcons.Trash, onClick = onDelete)
            }
        }
    }
}

private val SCREEN_TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS").withZone(ZoneId.systemDefault())
