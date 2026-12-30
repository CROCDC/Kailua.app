package app.kailua.core.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import app.kailua.core.nmea.GeoPoint
import kotlin.math.cos

/** Unos 100 metros: que amarrado no se dibuje el temblor del GPS a pantalla completa. */
private const val MIN_SPAN_DEG = 0.001

/** Dónde va cada lugar en un dibujo sin carta: escala pareja y el norte arriba, centrado en el rectángulo. */
fun List<GeoPoint>.fitIn(width: Float, height: Float): (GeoPoint) -> Offset {
    val north = maxOf { it.latitude }
    val south = minOf { it.latitude }
    val west = minOf { it.longitude }
    val east = maxOf { it.longitude }
    // Un grado de longitud es más corto que uno de latitud.
    val shrink = cos(Math.toRadians((north + south) / 2))
    val scale = minOf(width / ((east - west) * shrink).coerceAtLeast(MIN_SPAN_DEG), height / (north - south).coerceAtLeast(MIN_SPAN_DEG))
    val left = (width - (east - west) * shrink * scale) / 2
    val top = (height - (north - south) * scale) / 2
    return { Offset((left + (it.longitude - west) * shrink * scale).toFloat(), (top + (north - it.latitude) * scale).toFloat()) }
}

/** La flecha del norte, en la esquina de arriba a la derecha. */
fun DrawScope.drawNorth(color: Color) {
    val x = size.width - 22.dp.toPx()
    val y = 14.dp.toPx()
    val arrow = Path().apply {
        moveTo(x, y)
        lineTo(x + 7.dp.toPx(), y + 20.dp.toPx())
        lineTo(x, y + 15.dp.toPx())
        lineTo(x - 7.dp.toPx(), y + 20.dp.toPx())
        close()
    }
    drawPath(arrow, color)
}
