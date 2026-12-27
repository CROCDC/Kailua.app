package app.kailua.sonda.panel

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kailua.core.nmea.ApparentWind
import app.kailua.core.nmea.PositionFix
import app.kailua.sonda.LinkStatus
import app.kailua.sonda.ProbeState
import app.kailua.sonda.Reading
import app.kailua.sonda.SondaTheme
import app.kailua.sonda.current
import app.kailua.sonda.decimal

@Composable
fun Panel(state: ProbeState, onMark: () -> Unit, onOpenApp: () -> Unit) = SondaTheme {
    var minimized by rememberSaveable { mutableStateOf(false) }
    if (minimized) {
        Button(onClick = { minimized = false }) { Text("Kailua") }
        return@SondaTheme
    }
    Column(
        modifier = Modifier
            .width(IntrinsicSize.Max)
            .background(Color.White)
            .border(2.dp, Color.Black)
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { onOpenApp() }) }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            state.status.label,
            color = if (state.status == LinkStatus.CONNECTED) OK else BAD,
            fontWeight = FontWeight.Bold,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Instrument("Viento ap.", windText(state), stale = state.wind.isOld(state.nowMs))
            Instrument("SOG", sogText(state), stale = state.fix.isOld(state.nowMs))
        }
        Text("Fase ${state.phases.lastOrNull()?.number ?: "-"} · ${decimal(state.linesPerSecond)} frases/s", color = Color.Black)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = onMark, enabled = state.running) { Text("Nueva fase") }
            OutlinedButton(onClick = { minimized = true }) { Text("Minimizar") }
        }
    }
}

@Composable
private fun Instrument(label: String, value: String, stale: Boolean) = Column {
    Text(label, color = Color.Black)
    Text(value, color = if (stale) STALE else Color.Black, fontSize = 32.sp, fontWeight = FontWeight.Bold)
}

private fun windText(state: ProbeState): String {
    val wind: ApparentWind = state.wind.current(state.nowMs)?.value ?: return "--"
    val angle = wind.angleDeg?.let { " ${it.toInt()}°" }.orEmpty()
    return decimal(wind.speedKnots) + " kn" + angle
}

private fun sogText(state: ProbeState): String {
    val fix: PositionFix? = state.fix.current(state.nowMs)?.value
    return fix?.sogKnots?.let { decimal(it) + " kn" } ?: "--"
}

private fun Reading<*>?.isOld(nowMs: Long) = this?.isStale(nowMs) == true

private val OK = Color(0xFF1B5E20)
private val BAD = Color(0xFFB71C1C)
private val STALE = Color(0xFF9E9E9E)
