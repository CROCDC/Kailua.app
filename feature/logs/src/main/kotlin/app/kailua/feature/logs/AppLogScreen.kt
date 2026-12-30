package app.kailua.feature.logs

import android.text.format.Formatter
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kailua.core.domain.logs.LogFile

@Composable
fun AppLogRoute(viewModel: AppLogViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    AppLogScreen(
        state = state,
        onDownload = viewModel::download,
        onShare = { context.shareLog(viewModel.shareUri(it), it.mimeType) },
        onDelete = viewModel::delete,
    )
}

/** Para ver qué falló: errores, cortes de WiFi, memoria y por qué se cerró la app. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppLogScreen(
    state: AppLogState,
    onDownload: (LogFile) -> Unit,
    onShare: (LogFile) -> Unit,
    onDelete: (LogFile) -> Unit,
) = Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    var deleting by remember { mutableStateOf<LogFile?>(null) }
    val context = LocalContext.current
    Text("Errores, cortes de WiFi, memoria y cierres de la app. Si algo falla, compartí este archivo.")
    state.message?.let { Text(it, fontWeight = FontWeight.Bold) }
    state.files.forEach { log ->
        Text("${log.name} · ${Formatter.formatShortFileSize(context, log.bytes)}", fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onDownload(log) }) { Text("Descargar") }
            OutlinedButton(onClick = { onShare(log) }) { Text("Compartir") }
            OutlinedButton(onClick = { deleting = log }) { Text("Borrar") }
        }
    }
    // Al revés: lo último queda abajo y la lista lo sigue sola.
    LazyColumn(
        modifier = Modifier.weight(1f).fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline).padding(8.dp),
        reverseLayout = true,
    ) {
        items(state.lines.asReversed()) { Text(it, fontFamily = FontFamily.Monospace, fontSize = 13.sp) }
        if (state.lines.isEmpty()) item { Text("Todavía no se anotó nada.") }
    }
    deleting?.let { DeleteDialog(it, onDelete, onClose = { deleting = null }) }
}
