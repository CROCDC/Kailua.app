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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import app.kailua.core.domain.river.TideOutlook
import app.kailua.core.domain.river.WaterLevel
import app.kailua.core.ui.dayText
import app.kailua.core.ui.decimal
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * El agua de las últimas horas y de un día para adelante. Lo medido, lleno; lo que viene, punteado. El punto es ahora, cada
 * vuelta lleva su altura, y la medianoche dice qué día empieza.
 */
@Composable
internal fun TideChart(tide: TideOutlook, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelSmall.copy(color = colors.onSurface)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(170.dp)
            .background(colors.surfaceContainer, RoundedCornerShape(14.dp))
            .semantics { contentDescription = "La altura del agua: lo medido y lo que viene" },
    ) {
        val fromMs = tide.nowMs - BEFORE_MS
        val toMs = tide.nowMs + AFTER_MS
        val history = tide.history.filter { it.atMs >= fromMs }
        val curve = tide.curve.filter { it.atMs <= toMs }
        val all = history + curve
        val low = all.minOf { it.meters }
        val range = (all.maxOf { it.meters } - low).coerceAtLeast(0.5)
        val top = 30.dp.toPx()
        val bottom = size.height - 52.dp.toPx()
        val side = 12.dp.toPx()
        fun x(ms: Long) = side + (size.width - 2 * side) * (ms - fromMs) / (toMs - fromMs)
        fun y(meters: Double) = bottom - ((meters - low) / range).toFloat() * (bottom - top)
        fun at(level: WaterLevel) = Offset(x(level.atMs), y(level.meters))
        fun label(text: String, center: Float, y: Float, style: TextStyle) {
            val measured = measurer.measure(text, style)
            drawText(measured, topLeft = Offset((center - measured.size.width / 2).coerceIn(4f, size.width - measured.size.width - 4f), y))
        }

        val axis = size.height - 23.dp.toPx()
        val now = at(curve.first())
        sixHourMarks(fromMs, toMs).forEach { (ms, hour) ->
            val midnight = hour == 0
            drawLine(if (midnight) colors.outline else colors.outlineVariant, Offset(x(ms), top), Offset(x(ms), size.height - 24.dp.toPx()), (if (midnight) 2 else 1).dp.toPx())
            // La hora que caería encima de «ahora» no va: ahora ya dice qué hora es.
            if (abs(x(ms) - now.x) > NOW_ROOM.toPx()) {
                val text = if (midnight) dayText(ms, tide.nowMs) else "$hour h"
                label(text, x(ms), axis, style.copy(color = colors.onSurfaceVariant, fontWeight = if (midnight) FontWeight.Bold else style.fontWeight))
            }
        }
        drawLine(colors.onSurface, now, Offset(now.x, size.height - 24.dp.toPx()), 2.dp.toPx())
        label("ahora", now.x, axis, style.copy(fontWeight = FontWeight.Bold))
        line(curve.map(::at), Stroke(4.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 8.dp.toPx()))), colors.onSurface)
        line(history.map(::at), Stroke(4.dp.toPx(), cap = StrokeCap.Round), colors.onSurface)
        tide.turns.filter { it.atMs <= toMs }.forEach {
            val point = Offset(x(it.atMs), y(it.meters))
            drawCircle(colors.surface, 6.dp.toPx(), point)
            drawCircle(colors.onSurface, 6.dp.toPx(), point, style = Stroke(3.dp.toPx()))
            label("${decimal(it.meters)} m", point.x, if (it.high) point.y - 27.dp.toPx() else point.y + 7.dp.toPx(), style)
        }
        drawCircle(colors.onSurface, 8.dp.toPx(), now)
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

/** Lo que alcanza para ver de dónde viene el agua, y hasta dónde llegan las vueltas de la tabla. */
private const val BEFORE_MS = 6 * 3_600_000L
private const val AFTER_MS = 24 * 3_600_000L

/** Lo que ocupa la palabra «ahora» al pie, para cada lado. */
private val NOW_ROOM = 44.dp
