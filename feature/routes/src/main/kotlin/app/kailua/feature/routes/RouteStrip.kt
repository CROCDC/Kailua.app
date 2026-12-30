package app.kailua.feature.routes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kailua.core.domain.routes.Following
import app.kailua.core.ui.EstimatedMark
import app.kailua.core.ui.KailuaIcons
import app.kailua.core.ui.clockText

/** Al pie de los instrumentos, lo próximo que cambia en la derrota. Sin ninguna en marcha no ocupa lugar. */
@Composable
fun RouteStripRoute(onOpen: () -> Unit, viewModel: RoutesViewModel = hiltViewModel()) {
    val following by viewModel.following.collectAsStateWithLifecycle()
    following?.let {
        RouteStrip(it) {
            viewModel.open(it.route.id)
            onOpen()
        }
    }
}

@Composable
internal fun RouteStrip(following: Following, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val nowMs = following.outlook.ahead.first().atMs
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).semantics { role = Role.Button },
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(2.dp, colors.primary),
    ) {
        Row(Modifier.padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = following.headline(nowMs),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = following.outlook.arrivalMs?.let { "Llegás ${clockText(it, nowMs)} " } ?: "Llegás en más de un día ",
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                    )
                    EstimatedMark()
                }
            }
            Icon(KailuaIcons.ChevronRight, contentDescription = "Ver lo que viene", tint = colors.primary)
        }
    }
}

private fun Following.headline(nowMs: Long): String =
    weather.problem(nowMs)?.first
        ?: outlook.changes.firstOrNull()?.title(nowMs)
        ?: if (weather.forecast == null) "Bajando el pronóstico…" else "El viento sigue parecido hasta llegar"
