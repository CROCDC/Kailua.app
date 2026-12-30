package app.kailua.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kailua.core.domain.settings.Settings
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.update.InstalledVersion
import app.kailua.core.domain.update.Release
import app.kailua.core.domain.update.UpdateProgress
import app.kailua.core.domain.update.UpdateStatus
import app.kailua.core.ui.SailChoice
import app.kailua.core.ui.Toggle
import app.kailua.core.ui.rememberUpdateAction
import app.kailua.core.ui.sideAngle
import app.kailua.core.ui.updateText

/** Lo que se puede cambiar en los ajustes. */
data class SettingsActions(
    val setGateway: (host: String, port: Int) -> Unit = { _, _ -> },
    val setSimulator: (Boolean) -> Unit = {},
    val setAlignment: (Double) -> Unit = {},
    val setNight: (Boolean) -> Unit = {},
    val setFullBrightness: (Boolean) -> Unit = {},
    val checkForUpdate: () -> Unit = {},
    val update: (Release) -> Unit = {},
    val setHeadsails: (List<String>) -> Unit = {},
    val setUsualSails: (Sails) -> Unit = {},
)

@Composable
fun SettingsRoute(viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val update by viewModel.update.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    settings?.let {
        SettingsScreen(
            settings = it,
            installed = viewModel.installed,
            update = update,
            progress = progress,
            actions = SettingsActions(
                viewModel::setGateway,
                viewModel::setSimulator,
                viewModel::setAlignment,
                viewModel::setNight,
                viewModel::setFullBrightness,
                viewModel::checkForUpdate,
                rememberUpdateAction(viewModel::update),
                viewModel::setHeadsails,
                viewModel::setUsualSails,
            ),
        )
    }
}

/** @param update null mientras se está preguntando. */
@Composable
fun SettingsScreen(
    settings: Settings,
    installed: InstalledVersion,
    update: UpdateStatus?,
    progress: UpdateProgress,
    actions: SettingsActions,
) =
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).widthIn(max = 600.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Toggle("Tema nocturno", "Rojo sobre negro.", settings.night, actions.setNight)
        Toggle(
            title = "Brillo al máximo de día",
            hint = "Para leer al sol. Gasta más batería. Con el tema nocturno no actúa.",
            checked = settings.fullBrightness,
            onChange = actions.setFullBrightness,
        )
        HorizontalDivider()
        GatewaySection(settings, actions.setGateway)
        HorizontalDivider()
        AlignmentSection(settings.alignmentDeg, actions.setAlignment)
        HorizontalDivider()
        Section("Velas de siempre") {
            Text("Cada salida empieza con estas puestas. En la salida se cambian con un toque.")
            SailChoice(settings.usualSails, settings.headsails, actions.setUsualSails)
        }
        SailsSection(settings.headsails, actions.setHeadsails)
        HorizontalDivider()
        Toggle("Simulador", "Una navegación inventada, para probar la app en casa.", settings.simulator, actions.setSimulator)
        HorizontalDivider()
        VersionSection(installed, update, progress, actions)
    }

@Composable
private fun GatewaySection(settings: Settings, onSave: (String, Int) -> Unit) = Section("Gateway") {
    var host by rememberSaveable(settings.host) { mutableStateOf(settings.host) }
    var port by rememberSaveable(settings.port) { mutableStateOf(settings.port.toString()) }
    val validPort = port.toIntOrNull()?.takeIf { it in 1..65535 }
    val changed = host != settings.host || validPort != settings.port

    OutlinedTextField(host, { host = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Dirección") }, singleLine = true)
    OutlinedTextField(
        value = port,
        onValueChange = { port = it.trim() },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Puerto") },
        isError = validPort == null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    Button(
        onClick = { validPort?.let { onSave(host, it) } },
        enabled = changed && host.isNotEmpty() && validPort != null,
    ) { Text("Guardar gateway") }
}

@Composable
private fun AlignmentSection(alignmentDeg: Double, onChange: (Double) -> Unit) = Section("Alineación del anemómetro") {
    Text("Si apuntando al viento la app no marca 0°, corregila acá. Se suma al ángulo medido.")
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        OutlinedButton(onClick = { onChange((alignmentDeg - 1).coerceAtLeast(-180.0)) }) { Text("1° a babor") }
        Text(sideAngle(alignmentDeg), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        OutlinedButton(onClick = { onChange((alignmentDeg + 1).coerceAtMost(180.0)) }) { Text("1° a estribor") }
    }
}

@Composable
private fun SailsSection(headsails: List<String>, onSave: (List<String>) -> Unit) = Section("Velas de proa") {
    var text by rememberSaveable(headsails) { mutableStateOf(headsails.joinToString("\n")) }
    val names = text.lines().map(String::trim).filter(String::isNotEmpty).distinct()
    Text("Una por renglón. Son las que se eligen en Salidas.")
    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Velas") })
    Button(onClick = { onSave(names) }, enabled = names != headsails) { Text("Guardar velas") }
}

@Composable
private fun VersionSection(
    installed: InstalledVersion,
    update: UpdateStatus?,
    progress: UpdateProgress,
    actions: SettingsActions,
) = Section("Versión") {
    val browser = LocalUriHandler.current
    Text("${installed.name} · build ${installed.build} (${installed.commit})")
    when (update) {
        null -> Text("Buscando actualización…")
        is UpdateStatus.Available -> {
            Text("Hay una versión nueva: build ${update.release.build}. Se instala sola, sin perder datos.")
            Button(
                onClick = { actions.update(update.release) },
                enabled = progress is UpdateProgress.Idle || progress is UpdateProgress.Failed,
            ) { Text("Actualizar al build ${update.release.build}") }
            progress.updateText()?.let { Text(it, fontWeight = FontWeight.Bold) }
        }
        UpdateStatus.UpToDate -> Text("Estás al día.")
        UpdateStatus.Unknown -> {
            Text("No se pudo averiguar si hay una versión nueva. ¿Hay internet?")
            OutlinedButton(onClick = { browser.openUri(installed.downloadPage) }) { Text("Abrir la página de descargas") }
        }
    }
    if (update != null) OutlinedButton(onClick = actions.checkForUpdate) { Text("Buscar de nuevo") }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        content()
    }
