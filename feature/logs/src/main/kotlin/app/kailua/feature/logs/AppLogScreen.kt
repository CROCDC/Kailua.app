package app.kailua.feature.logs

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kailua.core.domain.logs.LogFile
import app.kailua.core.ui.KailuaIcons
import app.kailua.core.ui.QuietButton

@Composable
fun AppLogRoute(viewModel: AppLogViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    AppLogScreen(
        state = state,
        onDownload = viewModel::download,
        onShare = { context.shareLogs(listOf(viewModel.shareUri(it)), it.mimeType) },
        onDelete = viewModel::delete,
    )
}

/** Para ver qué falló: errores, cortes de WiFi, memoria y por qué se cerró la app. */
@Composable
fun AppLogScreen(
    state: AppLogState,
    onDownload: (LogFile) -> Unit,
    onShare: (LogFile) -> Unit,
    onDelete: (LogFile) -> Unit,
) = Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    var deleting by remember { mutableStateOf<LogFile?>(null) }
    val context = LocalContext.current
    Text("Errores, cortes de WiFi, memoria y cierres de la app. Si algo falla, compartí este archivo.")
    state.message?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
    state.files.forEach { log ->
        Text("${log.name} · ${Formatter.formatShortFileSize(context, log.bytes)}", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton("Descargar", Modifier.weight(1f), KailuaIcons.Download) { onDownload(log) }
            QuietButton("Compartir", Modifier.weight(1f), KailuaIcons.Share) { onShare(log) }
        }
        QuietButton("Borrar", Modifier.fillMaxWidth(), KailuaIcons.Trash) { deleting = log }
    }
    // Al revés: lo último queda abajo y la lista lo sigue sola.
    LazyColumn(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(12.dp))
            .padding(10.dp),
        reverseLayout = true,
    ) {
        items(state.lines.asReversed()) { Text(it, style = Raw) }
        if (state.lines.isEmpty()) item { Text("Todavía no se anotó nada.") }
    }
    deleting?.let { log -> DeleteDialog("¿Borrar este registro?", log.name, { onDelete(log) }, onClose = { deleting = null }) }
}
