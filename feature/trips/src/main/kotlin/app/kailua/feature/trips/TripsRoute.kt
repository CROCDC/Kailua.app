package app.kailua.feature.trips

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kailua.core.domain.trips.ExportedTrip
import app.kailua.core.domain.trips.TripExport

/** Con lugar a lo ancho, la lista queda a la izquierda y la salida elegida se ve al lado. */
private val TWO_PANES = 840.dp

@Composable
fun TripsRoute(viewModel: TripsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val advice by viewModel.advice.collectAsStateWithLifecycle()
    val open by viewModel.open.collectAsStateWithLifecycle()
    val exporting by viewModel.exporting.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(exporting?.ready) {
        exporting?.ready?.let {
            context.share(it)
            viewModel.exportShown()
        }
    }
    val trips = state ?: return
    val actions = TripsActions(
        start = viewModel::start,
        finish = viewModel::finish,
        resumeLast = viewModel::resumeLast,
        setSails = viewModel::setSails,
        setEngine = viewModel::setEngine,
        addNote = viewModel::addNote,
        accept = viewModel::accept,
        acceptOther = viewModel::acceptOther,
        reject = viewModel::reject,
        open = viewModel::open,
        exportGpx = { id -> viewModel.export(id, TripExport.GPX) },
        delete = viewModel::delete,
    )
    val detail: @Composable (OpenTrip, Boolean, Modifier) -> Unit = { trip, alone, modifier ->
        TripDetail(
            trip = trip,
            message = exporting?.takeIf { it.tripId == trip.id }?.message,
            headsails = trips.headsails,
            correcting = Correcting(edit = viewModel::edit, save = viewModel::correct, undo = viewModel::undo),
            onClose = (viewModel::close).takeIf { alone },
            onExport = { viewModel.export(trip.id, it) },
            onDelete = { viewModel.delete(trip.id) },
            modifier = modifier,
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val shown = open
        // Atrás deja la corrección sin guardar y vuelve a la salida; otra vez, a la lista.
        BackHandler(enabled = shown != null && (shown.draft != null || maxWidth < TWO_PANES)) {
            if (shown?.draft != null) viewModel.edit(null) else viewModel.close()
        }
        when {
            maxWidth >= TWO_PANES -> Row {
                TripsScreen(trips, advice, actions, Modifier.width(420.dp), exporting, openId = shown?.id)
                Box(Modifier.width(2.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
                if (shown == null) {
                    Text("Tocá una salida para ver su traza y sus números.", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    detail(shown, false, Modifier.weight(1f).padding(top = 4.dp))
                }
            }
            shown != null -> detail(shown, true, Modifier)
            else -> TripsScreen(trips, advice, actions, exporting = exporting)
        }
    }
}

private fun Context.share(export: ExportedTrip) {
    val send = Intent(Intent.ACTION_SEND)
        .setType(export.mimeType)
        .putExtra(Intent.EXTRA_STREAM, export.uri.toUri())
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    startActivity(Intent.createChooser(send, "Compartir la salida"))
}
