package app.kailua.sonda

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.kailua.sonda.AnemometerStatus.Level

@Composable
fun AnemometerCard(state: ProbeState) {
    val status = state.anemometerStatus
    val color = when (status.level) {
        Level.GOOD -> Color(0xFF1B5E20)
        Level.PARTIAL -> Color(0xFF8A4B00)
        Level.BAD -> Color(0xFFB71C1C)
        Level.UNKNOWN -> Color.Black
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(3.dp, color)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("Anemómetro", style = MaterialTheme.typography.titleMedium)
        Text(status.title, color = color, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
        Text(status.hint)

        val wind = state.wind.current(state.nowMs)
        Text(
            wind?.value?.let { now -> listOfNotNull("${decimal(now.speedKnots)} kn", now.angleDeg?.let(::sideLabel)).joinToString(" · ") }
                ?: "--",
            color = if (wind?.isStale(state.nowMs) == true) Color.Gray else Color.Black,
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Bold,
        )

        val air = state.anemometer
        Text(
            listOf(
                air.temperatureC.shown(state.nowMs, "°C"),
                "humedad " + air.humidityPercent.shown(state.nowMs, "%"),
                air.pressureHpa.shown(state.nowMs, "hPa"),
            ).joinToString(" · "),
        )
        air.checks().forEach { (label, seen) -> Text((if (seen) "✓ " else "–  ") + label) }
    }
}

private fun Reading<Double>?.shown(nowMs: Long, unit: String) =
    (current(nowMs)?.let { decimal(it.value) } ?: "--") + " " + unit
