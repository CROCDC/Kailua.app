package app.kailua.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kailua.core.domain.river.WindReading
import kotlin.math.roundToInt

/**
 * Las horas van en columnas, para compararlas de un vistazo, y cada fila dice qué es.
 *
 * @param current the column in progress, which is filled in. Null if none is.
 */
@Composable
fun WindTable(forecast: List<WindReading>, nowMs: Long, modifier: Modifier = Modifier, current: WindReading? = null) =
    Column(modifier.fillMaxWidth().ruleAbove().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val colors = MaterialTheme.colorScheme
        // El día va sobre su primera hora, y solo si alguna no es de hoy: a la noche, «2 h» sola confunde.
        val days = forecast.map { dayText(it.atMs, nowMs) }
        if (days.any { it != TODAY }) {
            WindRow("", forecast.indices.toList()) {
                val day = days[it].takeIf { day -> days.indexOf(day) == it }.orEmpty()
                Text(day, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)
            }
        }
        WindRow("", forecast) {
            val inProgress = it == current
            Text(
                text = hourText(it.atMs),
                modifier = if (inProgress) Modifier.background(colors.onSurface, RoundedCornerShape(50)).padding(horizontal = 6.dp) else Modifier,
                color = if (inProgress) colors.surface else colors.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                softWrap = false,
            )
        }
        WindRow("", forecast) { WindArrow(it, 24.dp) }
        WindRow("viento", forecast) { Text(it.knots.roundToInt().toString(), style = NumberStyle, fontSize = 30.sp) }
        WindRow("racha", forecast) { Text(it.gustKnots?.roundToInt()?.toString().orEmpty(), color = colors.onSurfaceVariant, style = NumberStyle, fontSize = 22.sp) }
    }

/** Una fila de la tabla: su nombre, y una celda por hora. */
@Composable
private fun <T> WindRow(label: String, hours: List<T>, cell: @Composable (T) -> Unit) = Row(
    modifier = Modifier.semantics(mergeDescendants = true) {},
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(label, Modifier.width(LABELS), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, softWrap = false)
    hours.forEach { Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { cell(it) } }
}

/** Hacia dónde sopla, con el norte arriba. Si es variable, una raya tenue que le guarda el lugar. */
@Composable
fun WindArrow(wind: WindReading, size: Dp, modifier: Modifier = Modifier) {
    val from = wind.fromDeg
    if (from == null) {
        Icon(KailuaIcons.Minus, contentDescription = null, modifier.size(size), tint = MaterialTheme.colorScheme.outlineVariant)
    } else {
        Icon(KailuaIcons.ArrowDown, contentDescription = null, modifier.size(size).rotate(from.toFloat()), tint = MaterialTheme.colorScheme.onSurface)
    }
}

/** La raya que separa lo de ahora de lo que viene, y un renglón del otro. */
@Composable
fun Modifier.ruleAbove(): Modifier {
    val line = MaterialTheme.colorScheme.outlineVariant
    return drawBehind { drawLine(line, Offset.Zero, Offset(size.width, 0f), 2.dp.toPx()) }
}

private val LABELS = 62.dp
