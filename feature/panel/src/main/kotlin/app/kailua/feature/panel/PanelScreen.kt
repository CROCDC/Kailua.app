package app.kailua.feature.panel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.panel.PanelSettings
import app.kailua.core.domain.panel.PanelSize
import app.kailua.core.ui.AlertBox
import app.kailua.core.ui.BigButton
import app.kailua.core.ui.Indicator
import app.kailua.core.ui.Segmented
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
    val session by viewModel.session.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.checkPermission() }
    settings?.let {
        PanelScreen(
            settings = it,
            granted = granted,
            indicators = viewModel.indicators,
            session = session,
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
fun PanelScreen(
    settings: PanelSettings,
    granted: Boolean,
    indicators: List<Indicator>,
    actions: PanelActions,
    session: BoatSession = BoatSession(),
) = Column(
    modifier = Modifier.verticalScroll(rememberScrollState()).widthIn(max = 600.dp).padding(bottom = 16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
) {
    if (!granted) {
        AlertBox("Falta un permiso", "Para verse encima de Navionics, Android pide habilitar «Mostrar sobre otras apps» para Kailua.")
        BigButton("Dar el permiso", selected = true, Modifier.fillMaxWidth(), onClick = actions.askPermission)
    }
    Toggle(
        title = "Panel sobre otras apps",
        hint = "Aparece solo al salir de Kailua. Se arrastra con el dedo; con doble toque vuelve a la app. " +
            "La cruz lo cierra hasta la próxima vez que salgas; la conexión y la grabación siguen.",
        checked = settings.enabled,
        onChange = actions.setEnabled,
    )
    Title("Tamaño")
    Segmented(PanelSize.entries, settings.size, { it.label }, Modifier.fillMaxWidth(), onSelect = actions.setSize)
    Title("Opacidad")
    Text("Al sol, 100 %. Más transparente deja ver la carta de abajo.")
    Segmented(OPACITIES, settings.opacity, { "${(it * 100).roundToInt()} %" }, Modifier.fillMaxWidth(), onSelect = actions.setOpacity)
    Title("Además del viento aparente y el SOG")
    indicators.forEach { indicator ->
        Toggle(
            title = indicator.name,
            hint = null,
            checked = indicator.id in settings.indicators,
            onChange = { actions.setIndicator(indicator.id, it) },
        )
    }
    Title("Así se ve")
    Preview(session, settings, indicators.filter { it.id in settings.indicators })
}

/** El panel de verdad, con los datos de ahora: lo que se cambia arriba se ve acá sin salir de la app. */
@Composable
private fun Preview(session: BoatSession, settings: PanelSettings, indicators: List<Indicator>) = BoxWithConstraints(
    modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(16.dp)).padding(12.dp),
    contentAlignment = Alignment.Center,
) {
    val room = maxWidth
    // Una sola cosa para quien busca por nombre: los botones del panel de verdad son los que flotan.
    Box(Modifier.alpha(settings.opacity).clearAndSetSemantics { contentDescription = "Muestra del panel" }) {
        Panel(session, settings.size, indicators, onOpenApp = {}, onClose = {}, maxWidth = room)
    }
}

@Composable
private fun Title(text: String) =
    Text(text, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleLarge)

private val OPACITIES = listOf(1f, 0.8f, 0.6f, PanelSettings.MIN_OPACITY)

private val PanelSize.label: String
    get() = when (this) {
        PanelSize.SMALL -> "Chico"
        PanelSize.MEDIUM -> "Mediano"
        PanelSize.LARGE -> "Grande"
    }
