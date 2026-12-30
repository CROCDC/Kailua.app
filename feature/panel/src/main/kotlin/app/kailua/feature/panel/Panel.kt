package app.kailua.feature.panel

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.LinkStatus
import app.kailua.core.domain.panel.PanelSize
import app.kailua.core.ui.Indicator
import app.kailua.core.ui.LargeAngle
import app.kailua.core.ui.LargeReading
import app.kailua.core.ui.Level
import app.kailua.core.ui.SimulatedBanner
import app.kailua.core.ui.WindRose
import app.kailua.core.ui.anemometerText
import app.kailua.core.ui.decimal
import app.kailua.core.ui.failsToRecord
import app.kailua.core.ui.linkTitle

/** Lo que flota sobre Navionics: viento aparente, su ángulo, velocidad, y si conecta y graba. */
@Composable
internal fun Panel(session: BoatSession, size: PanelSize, indicators: List<Indicator>, onOpenApp: () -> Unit) {
    var minimized by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val frame = Modifier.background(colors.surface).border(3.dp, colors.onSurface).padding(3.dp)
    if (minimized) {
        Minimized(session, frame, onRestore = { minimized = false })
        return
    }
    val boat = session.boat
    val width = size.fittedWidth()
    Column(frame.width(width).pointerInput(onOpenApp) { detectTapGestures(onDoubleTap = { onOpenApp() }) }) {
        SimulatedBanner(session.source)
        Status(session, onMinimize = { minimized = true })
        Cells(width * 0.4f) {
            LargeReading("Aparente, kn", boat.aws, boat, Modifier.weight(1f).fillMaxHeight(), ::decimal)
            LargeReading("SOG, kn", boat.sog, boat, Modifier.weight(1f).fillMaxHeight(), ::decimal)
        }
        Cells(width * 0.36f) {
            WindRose(boat, Modifier.weight(1f).fillMaxHeight(), withScale = false)
            LargeAngle("Ángulo", boat.awa, boat, Modifier.weight(1.3f).fillMaxHeight())
        }
        if (indicators.isNotEmpty()) {
            Cells(width * 0.28f) { indicators.forEach { it.content(boat, Modifier.weight(1f).fillMaxHeight()) } }
        }
    }
}

@Composable
private fun Cells(height: Dp, content: @Composable RowScope.() -> Unit) = Row(
    modifier = Modifier.height(height).padding(horizontal = 6.dp, vertical = 3.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    content = content,
)

private val PanelSize.width: Dp
    get() = when (this) {
        PanelSize.SMALL -> 200.dp
        PanelSize.MEDIUM -> 280.dp
        PanelSize.LARGE -> 380.dp
    }

/** El grande no entra en un teléfono: se achica hasta que se vea entero, también acostado. */
@Composable
private fun PanelSize.fittedWidth(): Dp {
    val screen = LocalConfiguration.current
    return minOf(width, screen.screenWidthDp.dp - 16.dp, (screen.screenHeightDp.dp - 80.dp) / 1.04f)
}

/** Lo que anda mal va en un bloque lleno: se nota aunque no se lea. */
@Composable
private fun Status(session: BoatSession, onMinimize: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val anemometer = session.anemometerText()
    val wrong = session.hasProblem()
    val ink = if (wrong) colors.onError else colors.onSurface
    val text = when {
        session.link != LinkStatus.CONNECTED -> session.linkTitle()
        anemometer.level == Level.BAD -> anemometer.title
        else -> "Conectado"
    }
    Row(
        modifier = Modifier.fillMaxWidth().background(if (wrong) colors.error else colors.surface),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$text · ${if (session.isRecording) "Grabando" else "Sin grabar"}",
            modifier = Modifier.weight(1f).padding(start = 8.dp),
            color = ink,
            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 16.sp, stepSize = 0.5.sp),
            fontWeight = FontWeight.Black,
            maxLines = 1,
        )
        Box(
            modifier = Modifier
                .size(48.dp, 40.dp)
                .clickable(role = Role.Button, onClick = onMinimize)
                .semantics { contentDescription = "Minimizar" },
            contentAlignment = Alignment.Center,
        ) { Box(Modifier.size(20.dp, 4.dp).background(ink)) }
    }
}

/** El botón chico: sigue avisando si algo anda mal. */
@Composable
private fun Minimized(session: BoatSession, frame: Modifier, onRestore: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val wrong = session.hasProblem()
    Column(frame.clickable(role = Role.Button, onClick = onRestore)) {
        SimulatedBanner(session.source)
        Text(
            text = "Kailua",
            modifier = Modifier.background(if (wrong) colors.error else colors.surface).padding(14.dp),
            color = if (wrong) colors.onError else colors.onSurface,
            fontWeight = FontWeight.Black,
            maxLines = 1,
        )
    }
}

private fun BoatSession.hasProblem() = link != LinkStatus.CONNECTED || failsToRecord || anemometerText().level == Level.BAD
