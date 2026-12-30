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
 * La flecha llena es el viento aparente; la marca hueca sobre el aro, el real estimado. Sin ángulo no hay ninguna.
 *
 * @param withScale los grados alrededor; en un tamaño chico solo ensucian.
 */
@Composable
fun WindRose(boat: BoatState, modifier: Modifier = Modifier, withScale: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val description = listOfNotNull(
        boat.awa?.let { "Viento aparente a ${sideAngle(it.value)}" },
        boat.twa?.let { "real estimado a ${sideAngle(it.value)}" },
    ).joinToString(", ").ifEmpty { "Sin dirección del viento" }

    Canvas(modifier.semantics { contentDescription = description }) {
        val rose = Rose(center, size.minDimension / 2)
        drawSides(rose, colors.port, colors.starboard, dashedStarboard = colors.isNight)
        if (withScale) drawScale(rose, colors.onSurface, measurer)
        drawHull(rose, colors.onSurface)
        boat.twa?.let {
            drawTrue(rose, it.value, if (boat.isStale(it)) colors.stale else colors.onSurface, colors.surface)
        }
        boat.awa?.let {
            drawApparent(rose, it.value, if (boat.isStale(it)) colors.stale else colors.onSurface, colors.surface)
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
    val width = rose.radius * 0.12f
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
            rose.at(angle.toDouble(), 0.87f),
            rose.at(angle.toDouble(), if (labeled) 0.76f else 0.81f),
            strokeWidth = rose.radius * if (labeled) 0.03f else 0.014f,
        )
        if (labeled) {
            val style = TextStyle(color, (rose.radius * 0.115f).toSp(), FontWeight.Black)
            val label = measurer.measure("${if (angle > 180) 360 - angle else angle}", style)
            val at = rose.at(angle.toDouble(), 0.64f)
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
    drawPath(hull, color, style = Stroke(rose.radius * 0.03f))
}

/** La flecha del viento aparente, por dentro del aro. El borde del color del fondo la despega de los grados. */
private fun DrawScope.drawApparent(rose: Rose, angle: Double, color: Color, background: Color) = rotate(angle.toFloat(), rose.center) {
    val (x, y) = rose.center
    val tail = y - rose.radius * 0.85f
    val half = rose.radius * 0.16f
    val arrow = Path().apply {
        moveTo(x, y - rose.radius * 0.3f)
        lineTo(x + half, tail)
        lineTo(x, tail + half * 0.6f)
        lineTo(x - half, tail)
        close()
    }
    drawPath(arrow, background, style = Stroke(rose.radius * 0.06f))
    drawPath(arrow, color)
}

/** La marca del viento real, sobre el aro: ahí nunca se pisa con la flecha del aparente. */
private fun DrawScope.drawTrue(rose: Rose, angle: Double, color: Color, background: Color) = rotate(angle.toFloat(), rose.center) {
    val (x, y) = rose.center
    val half = rose.radius * 0.11f
    val mark = Path().apply {
        moveTo(x, y - rose.radius * 0.84f)
        lineTo(x + half, y - rose.radius * 0.98f)
        lineTo(x - half, y - rose.radius * 0.98f)
        close()
    }
    drawPath(mark, background)
    drawPath(mark, color, style = Stroke(rose.radius * 0.035f))
}
