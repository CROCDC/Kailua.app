package app.kailua.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import app.kailua.core.domain.BoatState
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * El viento visto desde el barco, con la proa siempre arriba. El aro se llena desde la proa hasta
 * donde sopla el aparente, con el color de la banda: de qué lado viene y cuánto abre se ven sin leer.
 * La flecha llena, sobre el aro, es el aparente; el triángulo hueco, por dentro, el real estimado:
 * van en pistas distintas y nunca se tapan. En el centro, la velocidad del aparente y su ángulo.
 *
 * @param withScale los grados alrededor; en un tamaño chico solo ensucian.
 */
@Composable
fun WindDial(boat: BoatState, modifier: Modifier = Modifier, withScale: Boolean = true) {
    val description = listOfNotNull(
        boat.awa?.let { "Viento aparente a ${sideAngle(it.value)}" },
        boat.twa?.let { "real estimado a ${sideAngle(it.value)}" },
    ).joinToString(", ").ifEmpty { "Sin dirección del viento" }

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val diameter = min(maxWidth, maxHeight)
        Box(Modifier.requiredSize(diameter)) {
            Ring(boat, withScale, Modifier.fillMaxSize().semantics { contentDescription = description })
            DialCenter(boat, diameter)
        }
    }
}

/** Todo en unidades de un aro de 400 de diámetro: se ve igual en la tablet y en el panel chico. */
private class Dial(val center: Offset, val unit: Float) {
    /** @param angle grados desde la proa, a estribor. @param distance en unidades, desde el centro. */
    fun at(angle: Double, distance: Float): Offset {
        val rad = Math.toRadians(angle)
        return center + Offset(sin(rad).toFloat(), -cos(rad).toFloat()) * (distance * unit)
    }
}

private const val RADIUS = 180f

/** El alto de las cifras del centro: con cuatro, entran entre las marcas de los 90°. */
private const val NUMBER = 98
private const val DIAL_UNIT = 0.3f
private const val WIDTH = 34f

@Composable
private fun Ring(boat: BoatState, withScale: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val awa = boat.awa
    val twa = boat.twa
    Canvas(modifier) {
        val dial = Dial(center, size.minDimension / 400f)
        drawHull(dial, colors.hull)
        drawCircle(colors.track, RADIUS * dial.unit, center, style = Stroke(WIDTH * dial.unit))
        val sweep = awa?.value?.toFloat()
        if (awa != null && sweep != null) {
            val fill = when {
                boat.isStale(awa) -> colors.stale
                sweep < 0 -> colors.port
                else -> colors.starboard
            }
            val radius = RADIUS * dial.unit
            drawArc(fill, -90f, sweep, false, center - Offset(radius, radius), Size(radius * 2, radius * 2), style = Stroke(WIDTH * dial.unit))
        }
        drawTicks(dial, colors.onSurfaceVariant, colors.surface, sweep)
        if (withScale) drawScale(dial, colors.onSurfaceVariant, measurer, hidden = twa?.value)
        drawBow(dial, colors.onSurface)
        twa?.let { drawTrue(dial, it.value, if (boat.isStale(it)) colors.stale else colors.onSurface, colors.surface) }
        awa?.let { drawApparent(dial, it.value, if (boat.isStale(it)) colors.stale else colors.onSurface, colors.surface) }
    }
}

/** La velocidad del aparente y su ángulo: texto de verdad, que se puede leer en voz alta y probar. */
@Composable
private fun DialCenter(boat: BoatState, diameter: Dp) = Box(Modifier.fillMaxSize()) {
    val colors = MaterialTheme.colorScheme
    val unit = diameter / 400
    val density = LocalDensity.current
    fun size(units: Int): TextUnit = with(density) { (unit * units).toSp() }
    Text(
        text = "Viento aparente",
        modifier = Modifier.align(Alignment.TopCenter).baselineAt(unit * 126),
        color = colors.onSurfaceVariant,
        fontSize = size(22),
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        softWrap = false,
    )
    val aws = boat.aws
    val color = readingColor(aws, boat)
    // Lo que va al centro son las cifras; la unidad cuelga a la derecha. Si se centrara todo junto,
    // el número quedaría corrido a babor y la marca del viento real lo pisaría.
    val measurer = rememberTextMeasurer(cacheSize = 2)
    val unitStyle = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = size(NUMBER) * DIAL_UNIT)
    val unitWidth = if (aws == null) 0.dp else with(density) { measurer.measure(" kn", unitStyle).size.width.toDp() }
    Text(
        text = numberWithUnit(
            text = aws?.let { decimal(it.value) } ?: NO_DATA,
            unit = "kn".takeIf { aws != null },
            unitColor = colors.onSurfaceVariant.takeIf { color == colors.onSurface } ?: color,
            unitSize = DIAL_UNIT,
        ),
        modifier = Modifier.align(Alignment.TopCenter).offset(x = unitWidth / 2).baselineAt(unit * 222),
        color = color,
        style = NumberStyle.copy(fontSize = size(NUMBER)),
        maxLines = 1,
        softWrap = false,
    )
    val awa = boat.awa
    val below = Modifier.align(Alignment.TopCenter).offset(y = unit * 248)
    when {
        awa == null -> Text("sin dato", below, color = colors.onSurfaceVariant, fontSize = size(26), fontWeight = FontWeight.SemiBold, maxLines = 1)
        side(awa.value) == Side.NONE -> Text(
            text = sideAngle(awa.value),
            modifier = below,
            color = readingColor(awa, boat),
            style = NumberStyle.copy(fontSize = size(42)),
            maxLines = 1,
        )
        else -> SideChip(
            side = side(awa.value),
            stale = boat.isStale(awa),
            size = size(34),
            modifier = below,
            prefix = "${abs(awa.value.roundToInt())}° ",
            padding = PaddingValues(horizontal = unit * 14, vertical = unit * 6),
        )
    }
}

/** Pone el renglón de un texto a esa altura: así no depende de cuánto aire le deja la letra arriba. */
private fun Modifier.baselineAt(y: Dp) = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(placeable.width, placeable.height) { placeable.place(0, y.roundToPx() - placeable[FirstBaseline]) }
}

/** El casco, apenas marcado detrás del número: dice dónde está la proa sin competir con nada. */
private fun DrawScope.drawHull(dial: Dial, color: Color) {
    val (x, y) = dial.center
    val u = dial.unit
    val hull = Path().apply {
        moveTo(x, y - 134 * u)
        cubicTo(x + 46 * u, y - 88 * u, x + 62 * u, y - 30 * u, x + 58 * u, y + 26 * u)
        cubicTo(x + 56 * u, y + 68 * u, x + 48 * u, y + 106 * u, x + 38 * u, y + 138 * u)
        lineTo(x - 38 * u, y + 138 * u)
        cubicTo(x - 48 * u, y + 106 * u, x - 56 * u, y + 68 * u, x - 58 * u, y + 26 * u)
        cubicTo(x - 62 * u, y - 30 * u, x - 46 * u, y - 88 * u, x, y - 134 * u)
        close()
    }
    drawPath(hull, color)
}

/** Sobre lo lleno, las rayas van del color del fondo: se siguen contando. */
private fun DrawScope.drawTicks(dial: Dial, color: Color, onFill: Color, sweep: Float?) {
    for (angle in 10 until 360 step 10) {
        val major = angle % 30 == 0
        val signed = if (angle > 180) angle - 360 else angle
        val filled = sweep != null && (if (sweep > 0) signed > 0 && signed < sweep else signed < 0 && signed > sweep)
        drawLine(
            color = if (filled) onFill else color,
            start = dial.at(angle.toDouble(), RADIUS + WIDTH / 2 - 1),
            end = dial.at(angle.toDouble(), RADIUS + WIDTH / 2 - if (major) 13 else 9),
            strokeWidth = dial.unit * if (major) 4f else 2.2f,
        )
    }
}

/** Los grados, por dentro del aro. El que queda debajo de la marca del viento real no se dibuja. */
private fun DrawScope.drawScale(dial: Dial, color: Color, measurer: TextMeasurer, hidden: Double?) {
    val style = TextStyle(color = color, fontSize = (20 * dial.unit).toSp(), fontFamily = Barlow, fontWeight = FontWeight.SemiBold)
    for (angle in listOf(30, 60, 90, 120, 150, -30, -60, -90, -120, -150)) {
        if (hidden != null && abs(angle - hidden) < 14) continue
        val text = measurer.measure("${abs(angle)}", style)
        drawText(text, topLeft = dial.at(angle.toDouble(), RADIUS - 37) - Offset(text.size.width / 2f, text.size.height / 2f))
    }
}

private fun DrawScope.drawBow(dial: Dial, color: Color) {
    val (x, y) = dial.center
    val u = dial.unit
    val mark = Path().apply {
        moveTo(x, y - 190 * u)
        lineTo(x + 13 * u, y - 167 * u)
        lineTo(x - 13 * u, y - 167 * u)
        close()
    }
    drawPath(mark, color)
}

/** La flecha del viento aparente, sobre el aro. El borde del color del fondo la despega de lo lleno. */
private fun DrawScope.drawApparent(dial: Dial, angle: Double, color: Color, background: Color) = rotate(angle.toFloat(), dial.center) {
    val (x, y) = dial.center
    val u = dial.unit
    val arrow = Path().apply {
        moveTo(x, y - 144 * u)
        lineTo(x + 30 * u, y - 199 * u)
        lineTo(x, y - 187 * u)
        lineTo(x - 30 * u, y - 199 * u)
        close()
    }
    drawPath(arrow, background, style = Stroke(6 * u, join = StrokeJoin.Round))
    drawPath(arrow, color)
}

/** La marca del viento real, por dentro del aro: ahí nunca se pisa con la flecha del aparente. */
private fun DrawScope.drawTrue(dial: Dial, angle: Double, color: Color, background: Color) = rotate(angle.toFloat(), dial.center) {
    val (x, y) = dial.center
    val u = dial.unit
    val mark = Path().apply {
        moveTo(x, y - 120 * u)
        lineTo(x + 17 * u, y - 148 * u)
        lineTo(x - 17 * u, y - 148 * u)
        close()
    }
    drawPath(mark, background)
    drawPath(mark, color, style = Stroke(5 * u, join = StrokeJoin.Round))
}
