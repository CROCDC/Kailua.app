package app.kailua.feature.river

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import app.kailua.core.domain.river.TideOutlook
import app.kailua.core.domain.river.WaterLevel
import app.kailua.core.ui.decimal
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Lo medido, lleno; lo que viene, punteado. La raya parada es ahora, y cada vuelta del agua lleva su altura. */
@Composable
internal fun TideChart(tide: TideOutlook, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelSmall.copy(color = colors.onSurface)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(220.dp)
            .background(colors.surfaceContainer, RoundedCornerShape(14.dp))
            .semantics { contentDescription = "La altura del agua: lo medido y lo que viene" },
    ) {
        val fromMs = tide.nowMs - TideOutlook.HISTORY_MS
        val toMs = tide.curve.last().atMs
        val all = tide.history + tide.curve
        val low = all.minOf { it.meters }
        val range = (all.maxOf { it.meters } - low).coerceAtLeast(0.5)
        val top = 30.dp.toPx()
        val bottom = size.height - 52.dp.toPx()
        val side = 10.dp.toPx()
        fun x(ms: Long) = side + (size.width - 2 * side) * (ms - fromMs) / (toMs - fromMs)
        fun y(meters: Double) = bottom - ((meters - low) / range).toFloat() * (bottom - top)
        fun at(level: WaterLevel) = Offset(x(level.atMs), y(level.meters))
        fun label(text: String, center: Float, y: Float, style: TextStyle) {
            val measured = measurer.measure(text, style)
            drawText(measured, topLeft = Offset((center - measured.size.width / 2).coerceIn(4f, size.width - measured.size.width - 4f), y))
        }

        sixHourMarks(fromMs, toMs).forEach { (ms, hour) ->
            drawLine(colors.outlineVariant, Offset(x(ms), top), Offset(x(ms), size.height - 24.dp.toPx()), 1.dp.toPx())
            label("$hour h", x(ms), size.height - 23.dp.toPx(), style.copy(color = colors.onSurfaceVariant))
        }
        line(tide.curve.map(::at), Stroke(4.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 8.dp.toPx()))), colors.onSurface)
        line(tide.history.map(::at), Stroke(4.dp.toPx(), cap = StrokeCap.Round), colors.onSurface)
        drawLine(colors.onSurface, Offset(x(tide.nowMs), top), Offset(x(tide.nowMs), bottom + 8.dp.toPx()), 2.dp.toPx())
        tide.turns.forEach {
            val point = Offset(x(it.atMs), y(it.meters))
            drawCircle(colors.surface, 6.dp.toPx(), point)
            drawCircle(colors.onSurface, 6.dp.toPx(), point, style = Stroke(3.dp.toPx()))
            label("${decimal(it.meters)} m", point.x, if (it.high) point.y - 27.dp.toPx() else point.y + 7.dp.toPx(), style)
        }
    }
}

private fun DrawScope.line(points: List<Offset>, stroke: Stroke, color: Color) {
    if (points.isEmpty()) return
    val path = Path().apply {
        moveTo(points.first().x, points.first().y)
        points.drop(1).forEach { lineTo(it.x, it.y) }
    }
    drawPath(path, color, style = stroke)
}

/** Las 0, 6, 12 y 18 que caen en el gráfico. */
private fun sixHourMarks(fromMs: Long, toMs: Long): List<Pair<Long, Int>> {
    val start = Instant.ofEpochMilli(fromMs).atZone(ZoneId.systemDefault()).truncatedTo(ChronoUnit.DAYS)
    return generateSequence(start) { it.plusHours(6) }
        .takeWhile { it.toInstant().toEpochMilli() < toMs }
        .filter { it.toInstant().toEpochMilli() > fromMs }
        .map { it.toInstant().toEpochMilli() to it.hour }
        .toList()
}
