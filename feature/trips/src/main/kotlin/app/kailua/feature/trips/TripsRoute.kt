package app.kailua.feature.trips

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kailua.core.domain.trips.TripExport

@Composable
fun TripsRoute(viewModel: TripsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val advice by viewModel.advice.collectAsStateWithLifecycle()
    val open by viewModel.open.collectAsStateWithLifecycle()
    val context = LocalContext.current

    open?.let { trip ->
        BackHandler(onBack = viewModel::close)
        LaunchedEffect(trip.export) {
            trip.export?.let {
                context.share(it)
                viewModel.exportShown()
            }
        }
        TripDetail(
            trip = trip,
            onClose = viewModel::close,
            onExport = { viewModel.export(trip.id, it) },
            onDelete = { viewModel.delete(trip.id) },
        )
        return
    }
    state?.let {
        TripsScreen(
            state = it,
            advice = advice,
            actions = TripsActions(
                start = viewModel::start,
                finish = viewModel::finish,
                resumeLast = viewModel::resumeLast,
                setSails = viewModel::setSails,
                setEngine = viewModel::setEngine,
                addNote = viewModel::addNote,
                accept = viewModel::accept,
                reject = viewModel::reject,
                open = viewModel::open,
            ),
        )
    }
}

private fun Context.share(export: ReadyExport) {
    val send = Intent(Intent.ACTION_SEND)
        .setType(if (export.format == TripExport.GPX) "application/gpx+xml" else "text/csv")
        .putExtra(Intent.EXTRA_STREAM, export.uri.toUri())
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    startActivity(Intent.createChooser(send, "Compartir la salida"))
}
