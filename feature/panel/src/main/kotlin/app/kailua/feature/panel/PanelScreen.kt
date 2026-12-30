package app.kailua.feature.panel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kailua.core.domain.panel.PanelSettings
import app.kailua.core.domain.panel.PanelSize
import app.kailua.core.ui.Indicator
import app.kailua.core.ui.Toggle
import kotlin.math.roundToInt

/** Lo que se puede cambiar del panel. */
data class PanelActions(
    val askPermission: () -> Unit = {},
    val setEnabled: (Boolean) -> Unit = {},
    val setSize: (PanelSize) -> Unit = {},
    val setOpacity: (Float) -> Unit = {},
    val setIndicator: (id: String, shown: Boolean) -> Unit = { _, _ -> },
)

@Composable
fun PanelRoute(viewModel: PanelViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val granted by viewModel.granted.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.checkPermission() }
    settings?.let {
        PanelScreen(
            settings = it,
            granted = granted,
            indicators = viewModel.indicators,
            actions = PanelActions(
                viewModel::askPermission,
                viewModel::setEnabled,
                viewModel::setSize,
                viewModel::setOpacity,
                viewModel::setIndicator,
            ),
        )
    }
}

@Composable
fun PanelScreen(settings: PanelSettings, granted: Boolean, indicators: List<Indicator>, actions: PanelActions) = Column(
    modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).widthIn(max = 600.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
) {
    if (!granted) {
        Title("Falta un permiso")
        Text("Para verse encima de Navionics, Android pide habilitar «Mostrar sobre otras apps» para Kailua.")
        Button(onClick = actions.askPermission) { Text("Dar el permiso") }
        HorizontalDivider()
    }
    Toggle(
        title = "Panel sobre otras apps",
        hint = "Aparece solo al salir de Kailua. Se arrastra con el dedo; con doble toque vuelve a la app. " +
            "La cruz lo cierra hasta la próxima vez que salgas; la conexión y la grabación siguen.",
        checked = settings.enabled,
        onChange = actions.setEnabled,
    )
    HorizontalDivider()
    Title("Tamaño")
    Choice(PanelSize.entries, settings.size, { it.label }, actions.setSize)
    HorizontalDivider()
    Title("Opacidad")
    Text("Al sol, 100 %. Más transparente deja ver la carta de abajo.")
    Choice(OPACITIES, settings.opacity, { "${(it * 100).roundToInt()} %" }, actions.setOpacity)
    HorizontalDivider()
    Title("Además del viento aparente y el SOG")
    indicators.forEach { indicator ->
        Toggle(
            title = indicator.name,
            hint = null,
            checked = indicator.id in settings.indicators,
            onChange = { actions.setIndicator(indicator.id, it) },
        )
    }
}

@Composable
private fun <T> Choice(options: List<T>, chosen: T, label: (T) -> String, onChoose: (T) -> Unit) =
    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(
                selected = option == chosen,
                onClick = { onChoose(option) },
                label = { Text(label(option), Modifier.padding(vertical = 12.dp), fontWeight = FontWeight.Bold) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        }
    }

@Composable
private fun Title(text: String) =
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

private val OPACITIES = listOf(1f, 0.8f, 0.6f, PanelSettings.MIN_OPACITY)

private val PanelSize.label: String
    get() = when (this) {
        PanelSize.SMALL -> "Chico"
        PanelSize.MEDIUM -> "Mediano"
        PanelSize.LARGE -> "Grande"
    }
