package app.kailua.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kailua.core.domain.DataSource

/**
 * Avisa que lo que se ve no es el barco. Rayado como una cinta de obra: no se parece a nada más
 * de la app. Con datos en vivo no ocupa lugar.
 */
@Composable
fun SimulatedBanner(source: DataSource) {
    val text = when (source) {
        DataSource.LIVE -> return
        DataSource.SIMULATOR -> "SIMULADO"
        DataSource.REPLAY -> "SIMULADO · reproduciendo un registro"
    }
    val colors = MaterialTheme.colorScheme
    val (tape, gap) = if (colors.isNight) colors.stale to colors.background else colors.onSurface to colors.alert
    Box(
        modifier = Modifier.fillMaxWidth().heightIn(min = 30.dp).clipToBounds().background(gap).drawBehind {
            val step = 24.dp.toPx()
            var x = -size.height
            while (x < size.width) {
                drawLine(tape, Offset(x, size.height + 2), Offset(x + size.height + 4, -2f), strokeWidth = step * 0.36f)
                x += step
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            modifier = Modifier.background(gap).padding(horizontal = 14.dp, vertical = 2.dp),
            color = if (colors.isNight) colors.onSurface else colors.onAlert,
            style = MaterialTheme.typography.labelLarge,
            letterSpacing = 1.sp,
            maxLines = 1,
        )
    }
}
