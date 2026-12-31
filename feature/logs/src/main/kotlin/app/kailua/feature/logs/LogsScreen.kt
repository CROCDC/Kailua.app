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
import app.kailua.core.domain.logs.LogRecording
import app.kailua.core.ui.BigButton
import app.kailua.core.ui.KailuaDialog
import app.kailua.core.ui.KailuaIcons
import app.kailua.core.ui.QuietButton
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Lo que se puede hacer en el registro. */
data class LogsActions(
    val download: (LogRecording) -> Unit = {},
    val share: (LogRecording) -> Unit = {},
    val delete: (LogRecording) -> Unit = {},
    val replay: (LogRecording) -> Unit = {},
    val stopReplay: () -> Unit = {},
    val import: () -> Unit = {},
    val stopRecording: () -> Unit = {},
    val startRecording: () -> Unit = {},
)

/** Lo que llegó del barco. Lo que le pasó a la app va aparte: [AppLogRoute]. */
@Composable
fun InstrumentLogsRoute(viewModel: LogsViewModel = hiltViewModel()) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(OpenDocument()) { uri -> uri?.let { viewModel.import(it.toString()) } }
    // Lo que se graba crece: se vuelve a mirar cada tanto, con el reloj de la conexión.
    LaunchedEffect(if (session.isRecording) session.nowMs / GROWTH_CHECK_MS else null) { viewModel.refresh() }
    LogsScreen(
        session = session,
        logs = state,
        actions = LogsActions(
            download = viewModel::download,
            share = { context.shareLogs(viewModel.shareUris(it), it.files.singleOrNull()?.mimeType ?: "*/*") },
            delete = viewModel::delete,
            replay = viewModel::replay,
            stopReplay = viewModel::stopReplay,
            import = { picker.launch(arrayOf("*/*")) },
            stopRecording = viewModel::stopRecording,
            startRecording = viewModel::startRecording,
        ),
    )
}

/** Uno solo, o los dos archivos de una grabación juntos. */
internal fun Context.shareLogs(uris: List<String>, type: String) {
    val send = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.single().toUri())
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris.map { it.toUri() }))
    }
    send.setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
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
    var deleting by remember { mutableStateOf<LogRecording?>(null) }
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
                if (logs.recordings.isEmpty()) {
                    Text("Todavía no hay registros. Cada conexión al gateway es una grabación: todo lo que llegó (NMEA) y una planilla.")
                }
                if (session.recordingEnded) {
                    Text("Grabación terminada: ya se puede borrar. No se graba hasta tocar Grabar o hasta la próxima conexión.")
                    BigButton("Grabar", selected = true, Modifier.fillMaxWidth(), KailuaIcons.Record, onClick = actions.startRecording)
                }
                if (session.source == DataSource.REPLAY && session.link != LinkStatus.DISCONNECTED) {
                    BigButton("Cortar la reproducción", selected = true, Modifier.fillMaxWidth(), KailuaIcons.Close, onClick = actions.stopReplay)
                }
            }
        }
        items(logs.recordings, key = { it.id }) { recording ->
            SavedRecording(recording, recording.isIn(session.recording), actions, onDelete = { deleting = recording })
        }
    }
    deleting?.let { recording ->
        val what = if (recording.started == null) "este registro" else "esta grabación"
        DeleteDialog(
            title = "¿Borrar $what?",
            name = recording.title(isRecording = false),
            onDelete = { actions.delete(recording) },
            onClose = { deleting = null },
        )
    }
}

@Composable
internal fun DeleteDialog(title: String, name: String, onDelete: () -> Unit, onClose: () -> Unit) = KailuaDialog(
    title = title,
    text = "$name\nNo se puede recuperar. Lo que hayas descargado queda.",
    confirm = "Borrarlo",
    dismiss = "Cancelar",
    onConfirm = {
        onClose()
        onDelete()
    },
    onDismiss = onClose,
    confirmIcon = KailuaIcons.Trash,
)

/** La que se está grabando se puede llevar, pero para borrarla o reproducirla hay que terminarla. */
@Composable
private fun SavedRecording(recording: LogRecording, isRecording: Boolean, actions: LogsActions, onDelete: () -> Unit) = Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(16.dp),
    border = BorderStroke(2.dp, MaterialTheme.colorScheme.outlineVariant),
) {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val size = Formatter.formatShortFileSize(LocalContext.current, recording.bytes)
        Column {
            Text(recording.title(isRecording), style = MaterialTheme.typography.titleMedium)
            recording.span(isRecording)?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Text(recording.contents(size), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (isRecording) {
            QuietButton("Terminar la grabación", Modifier.fillMaxWidth(), KailuaIcons.Flag, onClick = actions.stopRecording)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton("Descargar", Modifier.weight(1f), KailuaIcons.Download) { actions.download(recording) }
            QuietButton("Compartir", Modifier.weight(1f), KailuaIcons.Share) { actions.share(recording) }
        }
        if (!isRecording) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (recording.nmea != null) QuietButton("Reproducir", Modifier.weight(1f), KailuaIcons.Play) { actions.replay(recording) }
                QuietButton("Borrar", Modifier.weight(1f), KailuaIcons.Trash, onClick = onDelete)
            }
        }
    }
}

/** Cada cuánto se vuelve a mirar cuánto ocupa lo que se está grabando. */
private const val GROWTH_CHECK_MS = 10_000L

private val SCREEN_TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS").withZone(ZoneId.systemDefault())
