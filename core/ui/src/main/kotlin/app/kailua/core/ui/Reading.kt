package app.kailua.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import app.kailua.core.domain.BoatState
import app.kailua.core.domain.Measurement
import app.kailua.core.domain.Quality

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
) = Column(modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
    Text(
        text = readingLabel(label, measurement),
        style = MaterialTheme.typography.titleMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(
            text = measurement?.let { format(it.value) } ?: NO_DATA,
            color = readingColor(measurement, boat),
            autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 240.sp, stepSize = 1.sp),
            maxLines = 1,
            softWrap = false,
            // Cifras del mismo ancho: el número no baila al cambiar.
            style = TextStyle(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
        )
    }
}

private fun readingLabel(label: String, measurement: Measurement<*>?) =
    if (measurement?.quality == Quality.ESTIMATED) "$label (est.)" else label

@Composable
private fun readingColor(measurement: Measurement<*>?, boat: BoatState) =
    if (measurement != null && boat.isStale(measurement)) {
        MaterialTheme.colorScheme.stale
    } else {
        MaterialTheme.colorScheme.onSurface
    }
