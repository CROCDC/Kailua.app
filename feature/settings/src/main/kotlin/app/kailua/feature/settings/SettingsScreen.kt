package app.kailua.feature.settings

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kailua.core.domain.settings.Settings
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.update.InstalledVersion
import app.kailua.core.domain.update.Release
import app.kailua.core.domain.update.UpdateProgress
import app.kailua.core.domain.update.UpdateStatus
import app.kailua.core.ui.BigButton
import app.kailua.core.ui.IconButton
import app.kailua.core.ui.KailuaIcons
import app.kailua.core.ui.Level
import app.kailua.core.ui.LevelBadge
import app.kailua.core.ui.ListRow
import app.kailua.core.ui.NumberStyle
import app.kailua.core.ui.QuietButton
import app.kailua.core.ui.SailChoice
import app.kailua.core.ui.Toggle
import app.kailua.core.ui.rememberInstallAction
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
    val install: (Release) -> Unit = {},
    val setHeadsails: (List<String>) -> Unit = {},
    val setUsualSails: (Sails) -> Unit = {},
)

/**
 * @param panel los ajustes del panel flotante, que viven en otro módulo.
 * @param navionics lo mismo, lo que se mira en Navionics.
 */
@Composable
fun SettingsRoute(
    viewModel: SettingsViewModel = hiltViewModel(),
    panel: @Composable () -> Unit = {},
    navionics: @Composable () -> Unit = {},
) {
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
                rememberInstallAction(viewModel::install),
                viewModel::setHeadsails,
                viewModel::setUsualSails,
            ),
            panel = panel,
            navionics = navionics,
        )
    }
}

/** Lo que no entra en un renglón tiene su página. */
private enum class Page(val title: String, val icon: ImageVector) {
    PANEL("Panel flotante", KailuaIcons.Window),
    NAVIONICS("Ruta de Navionics", KailuaIcons.Route),
    SAILS("Velas", KailuaIcons.Sailboat),
    ALIGNMENT("Alineación del anemómetro", KailuaIcons.Compass),
    GATEWAY("Gateway", KailuaIcons.Wifi),
    VERSION("Versión", KailuaIcons.Refresh),
}

/** Con lugar a lo ancho, la página elegida se ve al lado de la lista. */
private val TWO_PANES = 840.dp

/**
 * Lo que se cambia seguido se resuelve en la lista, con un toque. Lo demás muestra en su renglón
 * lo que vale ahora, y se abre para cambiarlo.
 *
 * @param update null mientras se está preguntando.
 */
@Composable
fun SettingsScreen(
    settings: Settings,
    installed: InstalledVersion,
    update: UpdateStatus?,
    progress: UpdateProgress,
    actions: SettingsActions,
    panel: @Composable () -> Unit = {},
    navionics: @Composable () -> Unit = {},
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    var chosen by rememberSaveable { mutableStateOf<Page?>(null) }
    val twoPanes = maxWidth >= TWO_PANES
    val shown = chosen ?: Page.PANEL.takeIf { twoPanes }
    val page: @Composable (Page) -> Unit = {
        when (it) {
            Page.PANEL -> panel()
            Page.NAVIONICS -> navionics()
            Page.SAILS -> SailsPage(settings, actions)
            Page.ALIGNMENT -> AlignmentPage(settings.alignmentDeg, actions.setAlignment)
            Page.GATEWAY -> GatewayPage(settings, actions.setGateway)
            Page.VERSION -> VersionPage(installed, update, progress, actions)
        }
    }
    val list: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(bottom = 16.dp)) {
            Box(Modifier.padding(horizontal = 8.dp)) { Toggle("Tema nocturno", "Rojo sobre negro.", settings.night, KailuaIcons.Moon, actions.setNight) }
            Box(Modifier.padding(horizontal = 8.dp)) {
                Toggle(
                    title = "Brillo al máximo de día",
                    hint = "Para leer al sol. Gasta más batería. Con el tema nocturno no actúa.",
                    checked = settings.fullBrightness,
                    icon = KailuaIcons.Sun,
                    onChange = actions.setFullBrightness,
                )
            }
            Page.entries.forEach { entry ->
                ListRow(
                    title = entry.title,
                    subtitle = entry.summary(settings, installed, update),
                    icon = entry.icon,
                    selected = entry == shown,
                    trailing = {
                        if (entry == Page.VERSION && update is UpdateStatus.Available) LevelBadge(Level.PARTIAL)
                        Icon(KailuaIcons.ChevronRight, contentDescription = null)
                    },
                ) { chosen = entry }
                if (entry == Page.GATEWAY) {
                    Box(Modifier.padding(horizontal = 8.dp)) {
                        Toggle("Simulador", "Una navegación inventada, para probar la app en casa.", settings.simulator, KailuaIcons.Play, actions.setSimulator)
                    }
                }
            }
        }
    }
    when {
        twoPanes -> Row {
            list(Modifier.width(440.dp))
            Box(Modifier.width(2.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
            Column(Modifier.weight(1f).padding(horizontal = 24.dp)) {
                shown?.let {
                    Text(it.title, Modifier.padding(bottom = 10.dp), style = MaterialTheme.typography.headlineMedium)
                    page(it)
                }
            }
        }
        shown != null -> Column(Modifier.fillMaxSize()) {
            BackHandler { chosen = null }
            Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(KailuaIcons.Back, "Volver") { chosen = null }
                Text(shown.title, style = MaterialTheme.typography.headlineSmall)
            }
            Box(Modifier.padding(horizontal = 16.dp)) { page(shown) }
        }
        else -> list(Modifier.fillMaxSize())
    }
}

private fun Page.summary(settings: Settings, installed: InstalledVersion, update: UpdateStatus?): String = when (this) {
    Page.PANEL -> "Sobre Navionics y otras apps"
    Page.NAVIONICS -> "Para que la salida empiece sola"
    Page.SAILS -> "De siempre: ${settings.usualSails.label}"
    Page.ALIGNMENT -> sideAngle(settings.alignmentDeg)
    Page.GATEWAY -> "${settings.host} : ${settings.port}"
    Page.VERSION -> when (update) {
        null -> "${installed.name} · buscando actualización…"
        is UpdateStatus.Available -> "${installed.name} · hay una nueva"
        UpdateStatus.UpToDate -> "${installed.name} · estás al día"
        UpdateStatus.Unknown -> installed.name
    }
}

@Composable
private fun PageColumn(content: @Composable ColumnScope.() -> Unit) = Column(
    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
) { content() }

@Composable
private fun GatewayPage(settings: Settings, onSave: (String, Int) -> Unit) = PageColumn {
    var host by rememberSaveable(settings.host) { mutableStateOf(settings.host) }
    var port by rememberSaveable(settings.port) { mutableStateOf(settings.port.toString()) }
    val validPort = port.toIntOrNull()?.takeIf { it in 1..65535 }
    val changed = host != settings.host || validPort != settings.port

    Text("De dónde llegan los datos del barco. La app solo escucha: nunca le escribe.")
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
    BigButton("Guardar gateway", selected = true, Modifier.fillMaxWidth(), enabled = changed && host.isNotEmpty() && validPort != null) {
        validPort?.let { onSave(host, it) }
    }
}

@Composable
private fun AlignmentPage(alignmentDeg: Double, onChange: (Double) -> Unit) = PageColumn {
    Text("Si apuntando al viento la app no marca 0°, corregila acá. Se suma al ángulo medido.")
    Text(sideAngle(alignmentDeg), Modifier.align(Alignment.CenterHorizontally), style = NumberStyle, fontSize = 56.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BigButton("1° a babor", selected = false, Modifier.weight(1f)) { onChange((alignmentDeg - 1).coerceAtLeast(-180.0)) }
        BigButton("1° a estribor", selected = false, Modifier.weight(1f)) { onChange((alignmentDeg + 1).coerceAtMost(180.0)) }
    }
}

@Composable
private fun SailsPage(settings: Settings, actions: SettingsActions) = PageColumn {
    Text("Velas de siempre", style = MaterialTheme.typography.titleLarge)
    Text("Cada salida empieza con estas puestas. En la salida se cambian con un toque.")
    SailChoice(settings.usualSails, settings.headsails, onChange = actions.setUsualSails)

    val headsails = settings.headsails
    var text by rememberSaveable(headsails) { mutableStateOf(headsails.joinToString("\n")) }
    val names = text.lines().map(String::trim).filter(String::isNotEmpty).distinct()
    Text("Velas de proa", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleLarge)
    Text("Una por renglón. Son las que se eligen navegando.")
    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Velas") })
    BigButton("Guardar velas", selected = true, Modifier.fillMaxWidth(), enabled = names != headsails) { actions.setHeadsails(names) }
}

@Composable
private fun VersionPage(
    installed: InstalledVersion,
    update: UpdateStatus?,
    progress: UpdateProgress,
    actions: SettingsActions,
) = PageColumn {
    val browser = LocalUriHandler.current
    Text("${installed.name} · build ${installed.build} (${installed.commit})", style = MaterialTheme.typography.titleMedium)
    when (update) {
        null -> Text("Buscando actualización…")
        is UpdateStatus.Available -> {
            Text("Hay una versión nueva: build ${update.release.build}. Se descarga sola, y se instala cuando digas, sin perder datos.")
            BigButton(
                text = "Instalar el build ${update.release.build}",
                selected = true,
                modifier = Modifier.fillMaxWidth(),
                icon = KailuaIcons.Download,
                enabled = !progress.accepted || progress is UpdateProgress.Failed,
            ) { actions.install(update.release) }
            progress.updateText()?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
        }
        UpdateStatus.UpToDate -> Text("Estás al día.")
        UpdateStatus.Unknown -> {
            Text("No se pudo averiguar si hay una versión nueva. ¿Hay internet?")
            QuietButton("Abrir la página de descargas", Modifier.fillMaxWidth()) { browser.openUri(installed.downloadPage) }
        }
    }
    if (update != null) QuietButton("Buscar de nuevo", Modifier.fillMaxWidth(), KailuaIcons.Refresh, onClick = actions.checkForUpdate)
}
