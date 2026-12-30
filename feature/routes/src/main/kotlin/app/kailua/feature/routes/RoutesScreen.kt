package app.kailua.feature.routes

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kailua.core.domain.routes.Route
import app.kailua.core.ui.AlertBox
import app.kailua.core.ui.BigButton
import app.kailua.core.ui.IconButton
import app.kailua.core.ui.KailuaDialog
import app.kailua.core.ui.KailuaIcons
import app.kailua.core.ui.QuietButton
import app.kailua.core.ui.decimal
import app.kailua.core.ui.drawNorth
import app.kailua.core.ui.fitIn

data class RoutesActions(
    val load: () -> Unit = {},
    val start: (routeId: Long) -> Unit = {},
    val stopFollowing: () -> Unit = {},
    val delete: (routeId: Long) -> Unit = {},
    val open: (routeId: Long) -> Unit = {},
)

@Composable
fun RoutesRoute(viewModel: RoutesViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(OpenDocument()) { uri -> uri?.let { viewModel.import(it.toString()) } }
    val opened by viewModel.opened.collectAsStateWithLifecycle()
    opened?.let {
        BackHandler(onBack = viewModel::close)
        OpenedRoute(it, viewModel)
        return
    }
    state?.let {
        RoutesScreen(
            state = it,
            notice = notice,
            actions = RoutesActions(
                // Android no conoce los GPX: pidiéndole solo ese tipo, no dejaría elegirlos.
                load = { picker.launch(arrayOf("*/*")) },
                start = viewModel::start,
                stopFollowing = viewModel::stopFollowing,
                delete = viewModel::delete,
                open = viewModel::open,
            ),
        )
    }
}

/** Las derrotas que se trajeron de otra app. Con lugar a lo ancho van de a dos o tres. */
@Composable
fun RoutesScreen(state: RoutesState, notice: ImportNotice?, actions: RoutesActions, modifier: Modifier = Modifier) = LazyVerticalGrid(
    columns = GridCells.Adaptive(330.dp),
    modifier = modifier.fillMaxSize().testTag("derrotas"),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    val whole: (String, @Composable () -> Unit) -> Unit = { key, content -> item(key, span = { GridItemSpan(maxLineSpan) }) { content() } }
    whole("cargar") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("Cargar un GPX", selected = true, Modifier.fillMaxWidth(), KailuaIcons.Download, onClick = actions.load)
            Text(
                "O desde la otra app: Compartir, y elegís Kailua.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    notice?.let {
        whole("aviso") { if (it.failed) AlertBox(it.title, it.hint) else Text(it.title, style = MaterialTheme.typography.titleMedium) }
    }
    val (now, others) = state.routes.partition { it.id == state.following?.id }
    items(now + others, key = { it.id }) { RouteCard(it, isFollowed = it.id == state.following?.id, state.onTrip, actions) }
    whole("sin carta") {
        Text(
            "Kailua no tiene carta: no avisa de bajos ni de obstáculos. Revisá la derrota en Navionics.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun RouteCard(route: Route, isFollowed: Boolean, onTrip: Boolean, actions: RoutesActions) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = if (isFollowed) BorderStroke(3.dp, colors.primary) else BorderStroke(2.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            var asking by remember { mutableStateOf(false) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    if (isFollowed) Text("En marcha", color = colors.primary, style = MaterialTheme.typography.labelLarge)
                    Text(route.name, style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${route.points.size} puntos · ${decimal(route.miles)} mn",
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                IconButton(KailuaIcons.Trash, "Borrar ${route.name}") { asking = true }
            }
            Sketch(route)
            QuietButton("Ver el viento que viene", Modifier.fillMaxWidth(), KailuaIcons.Wind) { actions.open(route.id) }
            if (isFollowed) {
                BigButton("Dejar de seguirla", selected = false, Modifier.fillMaxWidth(), KailuaIcons.Close, onClick = actions.stopFollowing)
            } else {
                val text = if (onTrip) "Seguir esta derrota" else "Arrancar con la salida"
                BigButton(text, selected = false, Modifier.fillMaxWidth(), KailuaIcons.Play) { actions.start(route.id) }
            }
            if (asking) {
                KailuaDialog(
                    title = "¿Borrar ${route.name}?",
                    text = "Las salidas que hiciste con ella quedan.",
                    confirm = "Borrarla",
                    dismiss = "Cancelar",
                    onConfirm = {
                        asking = false
                        actions.delete(route.id)
                    },
                    onDismiss = { asking = false },
                    confirmIcon = KailuaIcons.Trash,
                )
            }
        }
    }
}

/** El dibujo de la derrota, sin carta: alcanza para reconocerla. El círculo hueco es donde empieza. */
@Composable
private fun Sketch(route: Route) {
    val colors = MaterialTheme.colorScheme
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(110.dp)
            .background(colors.surfaceContainer, RoundedCornerShape(14.dp))
            .semantics { contentDescription = "Dibujo de la derrota, el norte arriba" },
    ) {
        val margin = 18.dp.toPx()
        val places = route.points.map { it.position }
        // A la derecha va la flecha del norte: ningún punto la puede pisar.
        val at = places.fitIn(size.width - margin - 48.dp.toPx(), size.height - 2 * margin)
        val points = places.map { at(it) + Offset(margin, margin) }
        val line = Path().apply { points.forEachIndexed { index, it -> if (index == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
        drawPath(line, colors.primary, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        if (points.size <= MAX_DOTS) points.forEach { drawCircle(colors.primary, 5.dp.toPx(), it) }
        drawCircle(colors.surface, 8.dp.toPx(), points.first())
        drawCircle(colors.onSurface, 8.dp.toPx(), points.first(), style = Stroke(4.dp.toPx()))
        drawCircle(colors.onSurface, 8.dp.toPx(), points.last())
        drawNorth(colors.onSurface)
    }
}

/** Con más, los puntos taparían la línea. */
private const val MAX_DOTS = 25
