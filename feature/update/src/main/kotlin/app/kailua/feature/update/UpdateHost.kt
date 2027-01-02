package app.kailua.feature.update

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kailua.core.domain.update.Release
import app.kailua.core.domain.update.UpdateProgress
import app.kailua.core.ui.BigButton
import app.kailua.core.ui.KailuaDialog
import app.kailua.core.ui.KailuaIcons
import app.kailua.core.ui.rememberInstallAction
import app.kailua.core.ui.updateText

/** Va arriba de todo: con la versión nueva ya descargada pregunta si se instala, y después cuenta cómo viene. */
@Composable
fun UpdateHost(viewModel: UpdateViewModel = hiltViewModel()) {
    val offer by viewModel.offer.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val install = rememberInstallAction(viewModel::install)
    offer?.let { UpdateDialog(it, onInstall = { install(it) }, onDismiss = viewModel::notNow) }
    UpdateBanner(progress, onRetry = install, onConfirm = viewModel::confirm)
}

@Composable
private fun UpdateDialog(release: Release, onInstall: () -> Unit, onDismiss: () -> Unit) = KailuaDialog(
    title = "Hay una versión nueva",
    text = "El build ${release.build} ya está descargado. Al instalarlo la app se cierra un momento. No se pierden datos ni ajustes.",
    confirm = "Instalar",
    dismiss = "Ahora no",
    onConfirm = onInstall,
    onDismiss = onDismiss,
    confirmIcon = KailuaIcons.Download,
)

/** Cómo viene, desde que se dijo que se instale. Si hace falta tocar algo, el botón está ahí mismo. */
@Composable
private fun UpdateBanner(progress: UpdateProgress, onRetry: (Release) -> Unit, onConfirm: () -> Unit) {
    val text = progress.takeIf { it.accepted }?.updateText() ?: return
    Row(
        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        if (progress is UpdateProgress.Failed) BigButton("Reintentar", selected = true) { onRetry(progress.release) }
        if (progress is UpdateProgress.WaitingForConfirmation) BigButton("Confirmar", selected = true, onClick = onConfirm)
    }
}
