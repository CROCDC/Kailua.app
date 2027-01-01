package app.kailua.feature.trips

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.kailua.core.domain.trips.TripAnalysis
import app.kailua.core.ui.knots

/**
 * La velocidad de toda la salida, para encontrar cuándo pasó algo: al prender el motor o izar se ve el salto. Se
 * toca o se arrastra para elegir el momento. Llena, a vela; solo la línea, con motor, como en la traza.
 *
 * @param room de dónde a dónde se puede elegir: afuera se ve apagado.
 */
@Composable
internal fun SpeedStrip(analysis: TripAnalysis, atMs: Long, room: LongRange, onPick: (Long) -> Unit) {
    val speeds = remember(analysis) { analysis.speeds() }
    val startMs = analysis.record.trip.startedMs
    val lengthMs = analysis.durationMs.coerceAtLeast(1)
    val pick by rememberUpdatedState { fraction: Float -> onPick((startMs + (fraction * lengthMs).toLong()).wholeMinute().coerceIn(room)) }
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(96.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceContainer)
                .pointerInput(Unit) { detectTapGestures { pick(it.x / size.width) } }
                .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> pick(change.position.x / size.width) } }
                .progressSemantics((atMs - startMs).toFloat() / lengthMs)
                .semantics {
                    contentDescription = "Velocidad en la salida, para elegir el momento"
                    stateDescription = hour(atMs)
                    setProgress { pick(it); true }
                },
        ) {
            fun x(ms: Long) = (ms - startMs).toFloat() / lengthMs * size.width
            val top = 12.dp.toPx()
            val fastest = speeds.maxOfOrNull { it?.knots ?: 0.0 }?.coerceAtLeast(SLOWEST_TOP_KNOTS) ?: SLOWEST_TOP_KNOTS
            fun point(index: Int) = Offset((index + 0.5f) / speeds.size * size.width, size.height - (speeds[index]!!.knots / fastest).toFloat() * (size.height - top))
            for (run in speeds.runs()) {
                val sailing = speeds[run.first]!!.sailing
                val color = if (sailing) colors.primary else colors.onSurfaceVariant
                val line = Path().apply {
                    val first = point(run.first)
                    moveTo(first.x, first.y)
                    run.drop(1).forEach { index -> point(index).let { lineTo(it.x, it.y) } }
                }
                if (sailing) {
                    val area = Path().apply {
                        addPath(line)
                        lineTo(point(run.last).x, size.height)
                        lineTo(point(run.first).x, size.height)
                        close()
                    }
                    drawPath(area, color, alpha = 0.3f)
                }
                drawPath(line, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            // Cada cambio marcado, para no agregar dos veces el mismo.
            analysis.stages.drop(1).forEach {
                drawLine(colors.onSurface, Offset(x(it.fromMs), size.height), Offset(x(it.fromMs), size.height - 14.dp.toPx()), 3.dp.toPx())
            }
            val from = x(room.first)
            val to = x(room.last)
            drawRect(colors.surface, size = Size(from.coerceAtLeast(0f), size.height), alpha = 0.65f)
            drawRect(colors.surface, Offset(to, 0f), Size((size.width - to).coerceAtLeast(0f), size.height), alpha = 0.65f)
            val now = x(atMs)
            drawLine(colors.onSurface, Offset(now, 0f), Offset(now, size.height), 3.dp.toPx())
            drawCircle(colors.onSurface, 8.dp.toPx(), Offset(now, 8.dp.toPx()))
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            val style = MaterialTheme.typography.bodySmall
            Text(hour(startMs), color = colors.onSurfaceVariant, style = style)
            speeds.maxOfOrNull { it?.knots ?: 0.0 }?.let { Text("Velocidad, hasta ${knots(it)}", color = colors.onSurfaceVariant, style = style) }
            Text(hour(analysis.endMs), color = colors.onSurfaceVariant, style = style)
        }
    }
}

/** Un pedacito de la salida. */
internal data class Speed(val knots: Double, val sailing: Boolean)

/** La velocidad en pedacitos iguales, tantos como se distinguen en la pantalla. Null donde no hay datos. */
internal fun TripAnalysis.speeds(): List<Speed?> {
    val count = (durationMs / SHORTEST_PIECE_MS).coerceAtMost(MOST_PIECES).toInt()
    if (count == 0 || track.none { it.sogKnots != null }) return emptyList()
    val sums = DoubleArray(count)
    val samples = IntArray(count)
    val sailing = BooleanArray(count)
    for (point in track) {
        val sog = point.sogKnots ?: continue
        val piece = ((point.sample.atMs - record.trip.startedMs) * count / durationMs).toInt().coerceIn(0, count - 1)
        sums[piece] += sog
        samples[piece]++
        sailing[piece] = point.rig.isSailing
    }
    return List(count) { if (samples[it] == 0) null else Speed(sums[it] / samples[it], sailing[it]) }
}

/** Los ratos seguidos que se dibujan igual: ni saltan un hueco, ni juntan la vela con el motor. */
internal fun List<Speed?>.runs(): List<IntRange> {
    val runs = mutableListOf<IntRange>()
    forEachIndexed { index, speed ->
        if (speed == null) return@forEachIndexed
        val last = runs.lastOrNull()
        if (last != null && last.last == index - 1 && this[index - 1]?.sailing == speed.sailing) runs[runs.lastIndex] = last.first..index else runs += index..index
    }
    return runs
}

private const val MOST_PIECES = 240L
private const val SHORTEST_PIECE_MS = 5_000L

/** Amarrado, que el temblor del GPS no parezca una navegada. */
private const val SLOWEST_TOP_KNOTS = 3.0
