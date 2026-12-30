package app.kailua.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import app.kailua.core.domain.BoatState
import kotlin.math.cos
import kotlin.math.sin

/**
 * El viento visto desde el barco: la proa siempre arriba y cada flecha entrando desde donde sopla.
 * La llena es el viento aparente; la hueca, el real estimado. Sin ángulo no hay flecha.
 */
@Composable
fun WindRose(boat: BoatState, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val description = listOfNotNull(
        boat.awa?.let { "Viento aparente a ${sideAngle(it.value)}" },
        boat.twa?.let { "real estimado a ${sideAngle(it.value)}" },
    ).joinToString(", ").ifEmpty { "Sin dirección del viento" }

    Canvas(modifier.semantics { contentDescription = description }) {
        val rose = Rose(center, size.minDimension / 2)
        drawSides(rose, colors.port, colors.starboard, dashedStarboard = colors.isNight)
        drawScale(rose, colors.onSurface, measurer)
        drawHull(rose, colors.onSurface)
        boat.twa?.let {
            drawWind(rose, it.value, if (boat.isStale(it)) colors.stale else colors.onSurface, filled = false)
        }
        boat.awa?.let {
            drawWind(rose, it.value, if (boat.isStale(it)) colors.stale else colors.onSurface, filled = true)
        }
    }
}

/** Todo en proporción al radio, para que se vea igual en la pantalla y en un panel chico. */
private class Rose(val center: Offset, val radius: Float) {
    /** @param angle grados desde la proa, a estribor. @param distance en radios. */
    fun at(angle: Double, distance: Float): Offset {
        val rad = Math.toRadians(angle)
        return center + Offset(sin(rad).toFloat(), -cos(rad).toFloat()) * (radius * distance)
    }
}

private fun DrawScope.drawSides(rose: Rose, port: Color, starboard: Color, dashedStarboard: Boolean) {
    val width = rose.radius * 0.07f
    val radius = rose.radius - width / 2
    val topLeft = rose.center - Offset(radius, radius)
    val dash = if (dashedStarboard) PathEffect.dashPathEffect(floatArrayOf(width, width / 2)) else null
    drawArc(starboard, -90f, 180f, false, topLeft, Size(radius * 2, radius * 2), style = Stroke(width, pathEffect = dash))
    drawArc(port, 90f, 180f, false, topLeft, Size(radius * 2, radius * 2), style = Stroke(width))
}

private fun DrawScope.drawScale(rose: Rose, color: Color, measurer: TextMeasurer) {
    for (angle in 0 until 360 step 10) {
        val labeled = angle % 30 == 0
        drawLine(
            color,
            rose.at(angle.toDouble(), 0.92f),
            rose.at(angle.toDouble(), if (labeled) 0.84f else 0.88f),
            strokeWidth = rose.radius * if (labeled) 0.014f else 0.007f,
        )
        if (labeled) {
            val style = TextStyle(color, (rose.radius * 0.085f).toSp(), FontWeight.Bold)
            val label = measurer.measure("${if (angle > 180) 360 - angle else angle}", style)
            val at = rose.at(angle.toDouble(), 0.735f)
            drawText(label, topLeft = at - Offset(label.size.width / 2f, label.size.height / 2f))
        }
    }
}

/** El barco desde arriba, con la proa hacia el 0. */
private fun DrawScope.drawHull(rose: Rose, color: Color) {
    val (x, y) = rose.center
    val length = rose.radius * 0.26f
    val beam = rose.radius * 0.11f
    val hull = Path().apply {
        moveTo(x, y - length)
        quadraticTo(x + beam * 1.3f, y - length * 0.2f, x + beam * 0.75f, y + length)
        lineTo(x - beam * 0.75f, y + length)
        quadraticTo(x - beam * 1.3f, y - length * 0.2f, x, y - length)
        close()
    }
    drawPath(hull, color, style = Stroke(rose.radius * 0.014f))
}

private fun DrawScope.drawWind(rose: Rose, angle: Double, color: Color, filled: Boolean) = rotate(angle.toFloat(), rose.center) {
    val (x, y) = rose.center
    val tail = y - rose.radius * 0.93f
    val tip = y - rose.radius * 0.32f
    val half = rose.radius * if (filled) 0.1f else 0.075f
    val arrow = Path().apply {
        moveTo(x, tip)
        lineTo(x + half, tail)
        lineTo(x, tail + half * 0.6f)
        lineTo(x - half, tail)
        close()
    }
    if (filled) drawPath(arrow, color) else drawPath(arrow, color, style = Stroke(rose.radius * 0.018f))
}
