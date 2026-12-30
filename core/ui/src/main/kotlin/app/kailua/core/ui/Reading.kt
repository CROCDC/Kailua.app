package app.kailua.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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
    val estimated = measurement?.quality == Quality.ESTIMATED
    Text(if (estimated) "$label (est.)" else label, style = MaterialTheme.typography.titleMedium)
    Text(
        text = measurement?.let { format(it.value) } ?: NO_DATA,
        color = if (measurement != null && boat.isStale(measurement)) {
            MaterialTheme.colorScheme.stale
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
    )
}
