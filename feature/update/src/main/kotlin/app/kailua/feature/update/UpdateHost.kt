package app.kailua.feature.update

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kailua.core.domain.update.Release
import app.kailua.core.domain.update.UpdateProgress
import app.kailua.core.ui.updateText

/** Va arriba de todo: ofrece la versión nueva al arrancar y después cuenta cómo viene. */
@Composable
fun UpdateHost(viewModel: UpdateViewModel = hiltViewModel()) {
    val offer by viewModel.offer.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    offer?.let { UpdateDialog(it, onUpdate = { viewModel.update(it) }, onDismiss = viewModel::notNow) }
    UpdateBanner(progress, onRetry = viewModel::update)
}

@Composable
private fun UpdateDialog(release: Release, onUpdate: () -> Unit, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Hay una versión nueva") },
    text = {
        Text(
            "Build ${release.build}. Se descarga y se instala sola, sin perder datos ni ajustes. " +
                "Si estás conectado al barco, espera a que te desconectes para no cortar la grabación.",
        )
    },
    confirmButton = { Button(onClick = onUpdate) { Text("Actualizar") } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Ahora no") } },
)

@Composable
private fun UpdateBanner(progress: UpdateProgress, onRetry: (Release) -> Unit) {
    val text = progress.updateText() ?: return
    Row(
        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), fontWeight = FontWeight.Bold)
        if (progress is UpdateProgress.Failed) TextButton(onClick = { onRetry(progress.release) }) { Text("Reintentar") }
    }
}
