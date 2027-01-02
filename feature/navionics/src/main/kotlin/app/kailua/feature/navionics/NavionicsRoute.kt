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
    NavionicsScreen(granted, navigating, viewModel::askPermission, viewModel::openApps)
}

/** @param navigating lo último que se vio en Navionics. Null si todavía no se lo vio. */
@Composable
internal fun NavionicsScreen(granted: Boolean, navigating: Boolean?, askPermission: () -> Unit, openApps: () -> Unit) = Column(
    modifier = Modifier.verticalScroll(rememberScrollState()).widthIn(max = 600.dp).padding(bottom = 16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    Text("Al activar una ruta o empezar un trazado en Navionics, la salida empieza sola, aunque el barco esté quieto.")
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
        Text("Si dice «Configuración restringida»", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleLarge)
        Text("Android lo bloquea la primera vez, porque Kailua no viene de una tienda. Se destraba una sola vez:")
        Text("1. Tocá Aceptar en ese cartel. Hasta que no sale, la opción que sigue no aparece.")
        Text("2. Abrí las aplicaciones del teléfono, con este botón, y entrá a Kailua.")
        QuietButton("Abrir las aplicaciones", Modifier.fillMaxWidth(), onClick = openApps)
        Text("3. Elegí «Permitir configuración restringida». Está en los tres puntos de arriba o al final de esa pantalla.")
        Text("4. Volvé acá, abrí Accesibilidad y prendelo.")
        Text(
            "Si no está la opción, cerrá los ajustes, mantené apretado el ícono de Kailua en la pantalla de inicio, tocá " +
                "«Información de la app» y buscala ahí. No desinstales Kailua: se pierden las salidas y los registros.",
        )
    }
    Text("Kailua mira solo la pantalla de Navionics. No toca nada, y no guarda ni manda lo que ve.")
}
