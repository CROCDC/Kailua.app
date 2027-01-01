package app.kailua.feature.navionics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kailua.core.ui.AlertBox
import app.kailua.core.ui.BigButton
import app.kailua.core.ui.QuietButton

@Composable
fun NavionicsRoute(viewModel: NavionicsViewModel = hiltViewModel()) {
    val granted by viewModel.granted.collectAsStateWithLifecycle()
    val navigating by viewModel.navigating.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.checkPermission() }
    NavionicsScreen(granted, navigating, viewModel::askPermission, viewModel::openAppInfo)
}

/** @param navigating lo último que se vio en Navionics. Null si todavía no se lo vio. */
@Composable
internal fun NavionicsScreen(granted: Boolean, navigating: Boolean?, askPermission: () -> Unit, openAppInfo: () -> Unit) = Column(
    modifier = Modifier.verticalScroll(rememberScrollState()).widthIn(max = 600.dp).padding(bottom = 16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    Text("Con una ruta activa o un trazado en Navionics, la salida empieza apenas el barco se pone en marcha.")
    if (granted) {
        Text("Lo último que se vio", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleLarge)
        Text(
            when (navigating) {
                null -> "Nada todavía. Abrí Navionics con Kailua conectada."
                true -> "Una ruta activa o un trazado en curso."
                false -> "Ni ruta activa ni trazado."
            },
            style = MaterialTheme.typography.titleMedium,
        )
    } else {
        AlertBox("Falta un permiso", "En Accesibilidad, entrá a «${stringResource(R.string.navionics_service)}» y prendelo.")
        BigButton("Abrir Accesibilidad", selected = true, Modifier.fillMaxWidth(), onClick = askPermission)
        Text(
            "Si Android dice que la configuración es restringida, abrí los datos de la app, tocá los tres puntos de arriba y elegí " +
                "«Permitir configuración restringida». Después, volvé a intentar.",
        )
        QuietButton("Abrir los datos de la app", Modifier.fillMaxWidth(), onClick = openAppInfo)
    }
    Text("Kailua mira solo la pantalla de Navionics. No toca nada, y no guarda ni manda lo que ve.")
}
