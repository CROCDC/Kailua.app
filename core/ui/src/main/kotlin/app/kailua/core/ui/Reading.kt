package app.kailua.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.kailua.core.domain.BoatState
import app.kailua.core.domain.Measurement
import app.kailua.core.domain.Quality
import kotlin.math.abs
import kotlin.math.roundToInt

/** El tamaño de los títulos de los datos: lo fija la pantalla, para que todos midan lo mismo. */
val LocalReadingLabelSize = compositionLocalOf { 16.sp }

/** Un dato del barco en un renglón: `--` si no hay, atenuado si es viejo y con "est." si se estimó. */
@Composable
fun <T : Any> ReadingRow(
    label: String,
    measurement: Measurement<T>?,
    boat: BoatState,
    modifier: Modifier = Modifier,
    format: (T) -> String,
) = ValueRow(
    label = label,
    value = measurement?.let { format(it.value) } ?: NO_DATA,
    modifier = modifier,
    color = readingColor(measurement, boat),
    estimated = measurement?.quality == Quality.ESTIMATED,
)

/** Un renglón de título y valor, con su raya: para las listas de Barco y de una salida. */
@Composable
fun ValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    estimated: Boolean = false,
) {
    val line = MaterialTheme.colorScheme.outlineVariant
    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .drawBehind { drawLine(line, Offset(0f, size.height), Offset(size.width, size.height), 2.dp.toPx()) }
            .padding(vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
            if (estimated) EstimatedMark()
        }
        Text(value, color = color, style = NumberStyle, fontSize = 23.sp, maxLines = 1)
    }
}

/**
 * El mismo dato para leer de lejos: el número ocupa todo el lugar que le den.
 *
 * @param unit va chica, pegada al número: no compite con él.
 * @param markEstimated false si el grupo ya dice que es estimado.
 */
@Composable
fun <T : Any> LargeReading(
    label: String,
    measurement: Measurement<T>?,
    boat: BoatState,
    modifier: Modifier = Modifier,
    unit: String? = null,
    markEstimated: Boolean = true,
    format: (T) -> String,
) = Column(modifier.semantics(mergeDescendants = true) {}) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        ReadingLabel(label)
        if (markEstimated && measurement?.quality == Quality.ESTIMATED) EstimatedMark()
        StaleMark(measurement, boat)
    }
    Box(Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.CenterStart) {
        FittedNumber(measurement?.let { format(it.value) } ?: NO_DATA, unit.takeIf { measurement != null }, readingColor(measurement, boat))
    }
}

/**
 * Un ángulo respecto de la proa. La banda va con su color en el lugar del título: se entiende de
 * un vistazo, y de noche, cuando las dos son rojas, babor va lleno y estribor hueco.
 */
@Composable
fun LargeAngle(label: String, measurement: Measurement<Double>?, boat: BoatState, modifier: Modifier = Modifier) =
    Column(modifier.semantics(mergeDescendants = true) {}) {
        val side = measurement?.let { side(it.value) } ?: Side.NONE
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (side == Side.NONE) ReadingLabel(label) else SideChip(side, stale = boat.isStale(measurement!!), LocalReadingLabelSize.current)
            StaleMark(measurement, boat)
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.CenterStart) {
            FittedNumber(measurement?.let { "${abs(it.value.roundToInt())}°" } ?: NO_DATA, null, readingColor(measurement, boat))
        }
    }

/** Un número de un resumen, con su título abajo: lo que se mira de una salida. */
@Composable
fun Figure(label: String, value: String, modifier: Modifier = Modifier, unit: String? = null, size: TextUnit = 30.sp) =
    Column(modifier.semantics(mergeDescendants = true) {}) {
        val colors = MaterialTheme.colorScheme
        Text(numberWithUnit(value, unit, colors.onSurfaceVariant), color = colors.onSurface, style = NumberStyle, fontSize = size, maxLines = 1, softWrap = false)
        Text(label, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1)
    }

/** Un ángulo respecto de la proa, con el color de su banda. En la proa y en la popa no hay banda. */
@Composable
fun AngleChip(degrees: Double, modifier: Modifier = Modifier) = when (val side = side(degrees)) {
    Side.NONE -> Text(sideAngle(degrees), modifier, style = MaterialTheme.typography.titleSmall)
    else -> SideChip(side, stale = false, size = 16.sp, modifier, prefix = "${abs(degrees.roundToInt())}° ")
}

/** La banda, con su color. */
@Composable
internal fun SideChip(
    side: Side,
    stale: Boolean,
    size: TextUnit,
    modifier: Modifier = Modifier,
    prefix: String = "",
    padding: PaddingValues = PaddingValues(horizontal = 8.dp),
) {
    val colors = MaterialTheme.colorScheme
    val fill = when {
        stale -> colors.stale
        side == Side.PORT -> colors.port
        else -> colors.starboard
    }
    val hollow = colors.isNight && side == Side.STARBOARD
    val shape = RoundedCornerShape(percent = 28)
    Text(
        text = prefix + side.label.orEmpty().lowercase(),
        modifier = modifier
            .then(if (hollow) Modifier.border(2.dp, fill, shape) else Modifier.background(fill, shape))
            .padding(padding),
        color = if (hollow) fill else colors.surface,
        fontSize = size,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        softWrap = false,
    )
}

@Composable
private fun ReadingLabel(label: String) = Text(
    text = label,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    fontSize = LocalReadingLabelSize.current,
    fontWeight = FontWeight.SemiBold,
    maxLines = 1,
    softWrap = false,
)

/** Entre los 3 y los 6 segundos el dato sigue en pantalla, pero dice cuánto hace que no llega. */
@Composable
private fun StaleMark(measurement: Measurement<*>?, boat: BoatState) {
    if (measurement == null || !boat.isStale(measurement)) return
    val colors = MaterialTheme.colorScheme
    Text(
        text = "hace ${(boat.nowMs - measurement.atMs) / 1000} s",
        modifier = Modifier.border(2.dp, colors.stale, RoundedCornerShape(6.dp)).padding(horizontal = 5.dp),
        color = colors.onSurfaceVariant,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        softWrap = false,
    )
}

/** El número, tan grande como entre. La línea va más baja que la letra: arriba de una cifra no hay nada. */
@Composable
internal fun FittedNumber(text: String, unit: String?, color: Color) = Text(
    text = numberWithUnit(text, unit, MaterialTheme.colorScheme.onSurfaceVariant.takeIf { color == MaterialTheme.colorScheme.onSurface } ?: color),
    color = color,
    autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 300.sp, stepSize = 1.sp),
    maxLines = 1,
    softWrap = false,
    modifier = Modifier.tightDigits(),
    style = NumberStyle,
)

/**
 * Arriba de una cifra no hay nada, pero la letra le reserva lugar igual, y Android no deja achicar
 * el renglón de un texto de una sola línea. Esto mide el texto con más alto del que hay y lo
 * acomoda para que lo que entre justo sea la cifra: sale un tercio más grande.
 */
internal fun Modifier.tightDigits() = layout { measurable, constraints ->
    val roomy = if (constraints.hasBoundedHeight) {
        constraints.copy(minHeight = 0, maxHeight = (constraints.maxHeight / DIGITS_HEIGHT).roundToInt())
    } else {
        constraints
    }
    val placeable = measurable.measure(roomy)
    layout(placeable.width, (placeable.height * DIGITS_HEIGHT).roundToInt()) {
        placeable.place(0, -(placeable.height * DIGITS_TOP).roundToInt())
    }
}

/** De un renglón de Barlow, que mide 1,2 veces el tamaño de la letra: dónde empieza la cifra y cuánto ocupa con su coma. */
private const val DIGITS_TOP = 0.26f / 1.2f
private const val DIGITS_HEIGHT = 0.9f / 1.2f

/** La unidad, en tamaños del número al que acompaña. */
internal const val UNIT_SIZE = 0.36f

internal fun numberWithUnit(text: String, unit: String?, unitColor: Color, unitSize: Float = UNIT_SIZE): AnnotatedString = buildAnnotatedString {
    append(text)
    if (unit != null) {
        withStyle(SpanStyle(fontSize = unitSize.em, fontFamily = Barlow, fontWeight = FontWeight.SemiBold, color = unitColor)) {
            append(" $unit")
        }
    }
}

@Composable
internal fun readingColor(measurement: Measurement<*>?, boat: BoatState) =
    if (measurement != null && boat.isStale(measurement)) {
        MaterialTheme.colorScheme.stale
    } else {
        MaterialTheme.colorScheme.onSurface
    }
