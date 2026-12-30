package app.kailua.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kailua.core.domain.BoatState
import app.kailua.core.domain.Measurement
import app.kailua.core.domain.Quality
import kotlin.math.abs
import kotlin.math.roundToInt

/** Un dato del barco: `--` si no hay, atenuado si es viejo y con "est." si se estimó. */
@Composable
fun <T : Any> ReadingRow(
    label: String,
    measurement: Measurement<T>?,
    boat: BoatState,
    modifier: Modifier = Modifier,
    format: (T) -> String,
) = Row(
    modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(readingLabel(label, measurement), style = MaterialTheme.typography.titleMedium)
    Text(
        text = measurement?.let { format(it.value) } ?: NO_DATA,
        color = readingColor(measurement, boat),
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
    )
}

/** El mismo dato para leer de lejos: ocupa todo el lugar que le den. */
@Composable
fun <T : Any> LargeReading(
    label: String,
    measurement: Measurement<T>?,
    boat: BoatState,
    modifier: Modifier = Modifier,
    format: (T) -> String,
) = Labeled(readingLabel(label, measurement), modifier) {
    FittedNumber(measurement?.let { format(it.value) } ?: NO_DATA, readingColor(measurement, boat))
}

/** Un ángulo respecto de la proa, sobre un bloque del color de su banda: se entiende de un vistazo. */
@Composable
fun LargeAngle(label: String, measurement: Measurement<Double>?, boat: BoatState, modifier: Modifier = Modifier) =
    Labeled(readingLabel(label, measurement), modifier) {
        if (measurement == null) {
            FittedNumber(NO_DATA, MaterialTheme.colorScheme.onSurface)
            return@Labeled
        }
        val colors = MaterialTheme.colorScheme
        val side = side(measurement.value)
        val fill = when {
            boat.isStale(measurement) -> colors.stale
            side == Side.PORT -> colors.port
            side == Side.STARBOARD -> colors.starboard
            else -> colors.onSurface
        }
        // De noche las dos bandas son rojas: estribor va hueco.
        val hollow = colors.isNight && side == Side.STARBOARD
        val ink = if (hollow) colors.onSurface else colors.surface
        val block = Modifier.fillMaxSize().then(if (hollow) Modifier.border(3.dp, fill) else Modifier.background(fill))
        BoxWithConstraints(block.padding(horizontal = 8.dp, vertical = 2.dp)) {
            val number: @Composable (Modifier) -> Unit = {
                Box(it, contentAlignment = Alignment.Center) { FittedNumber("${abs(measurement.value.roundToInt())}°", ink) }
            }
            if (maxWidth > maxHeight * 2.4f) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    number(Modifier.weight(1f).fillMaxHeight())
                    side.label?.let {
                        Box(Modifier.weight(1.2f).fillMaxHeight(), contentAlignment = Alignment.Center) { FittedNumber(it, ink) }
                    }
                }
            } else {
                Column {
                    number(Modifier.weight(3f).fillMaxWidth())
                    side.label?.let {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { FittedNumber(it, ink) }
                    }
                }
            }
        }
    }

@Composable
private fun Labeled(label: String, modifier: Modifier, content: @Composable () -> Unit) =
    Column(modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurface,
            autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 18.sp, stepSize = 1.sp),
            maxLines = 1,
            style = TextStyle(fontWeight = FontWeight.Bold),
        )
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { content() }
    }

@Composable
private fun FittedNumber(text: String, color: Color) = Text(
    text = text,
    color = color,
    autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 300.sp, stepSize = 1.sp),
    maxLines = 1,
    softWrap = false,
    // Cifras del mismo ancho: el número no baila al cambiar.
    style = TextStyle(
        fontWeight = FontWeight.Black,
        fontFeatureSettings = "tnum",
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
    ),
)

private fun readingLabel(label: String, measurement: Measurement<*>?) =
    if (measurement?.quality == Quality.ESTIMATED) "$label (est.)" else label

@Composable
private fun readingColor(measurement: Measurement<*>?, boat: BoatState) =
    if (measurement != null && boat.isStale(measurement)) {
        MaterialTheme.colorScheme.stale
    } else {
        MaterialTheme.colorScheme.onSurface
    }
