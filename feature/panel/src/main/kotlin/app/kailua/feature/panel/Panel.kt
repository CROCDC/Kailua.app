package app.kailua.feature.panel

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.BoatState
import app.kailua.core.domain.LinkStatus
import app.kailua.core.domain.panel.PanelSize
import app.kailua.core.ui.Indicator
import app.kailua.core.ui.LargeReading
import app.kailua.core.ui.Level
import app.kailua.core.ui.LocalReadingLabelSize
import app.kailua.core.ui.SimulatedBanner
import app.kailua.core.ui.WindDial
import app.kailua.core.ui.alert
import app.kailua.core.ui.anemometerText
import app.kailua.core.ui.decimal
import app.kailua.core.ui.failsToRecord
import app.kailua.core.ui.linkTitle
import app.kailua.core.ui.onAlert

private val Shape = RoundedCornerShape(14.dp)

/**
 * Lo que flota sobre Navionics: el mismo aro del viento que en la app, con la velocidad y el
 * ángulo del aparente en el centro, y abajo el SOG y lo que se haya elegido.
 */
@Composable
internal fun Panel(
    session: BoatSession,
    size: PanelSize,
    indicators: List<Indicator>,
    onOpenApp: () -> Unit,
    onClose: () -> Unit,
) {
    var minimized by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val frame = Modifier.clip(Shape).background(colors.surface).border(3.dp, colors.onSurface, Shape).padding(3.dp)
    if (minimized) {
        Minimized(session, frame, onRestore = { minimized = false })
        return
    }
    val boat = session.boat
    val cells: List<@Composable (Modifier) -> Unit> =
        listOf<@Composable (Modifier) -> Unit>({ LargeReading("SOG", boat.sog, boat, it, unit = "kn", format = ::decimal) }) +
            indicators.map { indicator -> { modifier: Modifier -> indicator.content(boat, modifier) } }
    val rows = cells.chunked(2)
    val width = size.fittedWidth(rows.size)
    Column(frame.width(width).pointerInput(onOpenApp) { detectTapGestures(onDoubleTap = { onOpenApp() }) }) {
        SimulatedBanner(session.source)
        Status(session, onMinimize = { minimized = true }, onClose)
        WindDial(boat, Modifier.padding(horizontal = 6.dp).fillMaxWidth().height(width - 18.dp), withScale = size != PanelSize.SMALL)
        CompositionLocalProvider(LocalReadingLabelSize provides if (size == PanelSize.SMALL) 14.sp else 16.sp) {
            rows.forEach { row ->
                Row(
                    modifier = Modifier.height(width * ROW_HEIGHT).padding(horizontal = 10.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    row.forEach { cell -> cell(Modifier.weight(1f).fillMaxHeight()) }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** El alto de cada fila de números, en anchos del panel. */
private const val ROW_HEIGHT = 0.3f

private val PanelSize.width: Dp
    get() = when (this) {
        PanelSize.SMALL -> 200.dp
        PanelSize.MEDIUM -> 280.dp
        PanelSize.LARGE -> 380.dp
    }

/** El grande no entra en un teléfono: se achica hasta que se vea entero, también acostado. */
@Composable
private fun PanelSize.fittedWidth(rows: Int): Dp {
    val screen = LocalConfiguration.current
    return minOf(width, screen.screenWidthDp.dp - 16.dp, (screen.screenHeightDp.dp - 120.dp) / (1 + ROW_HEIGHT * rows))
}

/** Lo que anda mal va en un bloque lleno: se nota aunque no se lea. */
@Composable
private fun Status(session: BoatSession, onMinimize: () -> Unit, onClose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val anemometer = session.anemometerText()
    val wrong = session.hasProblem()
    val ink = if (wrong) colors.onAlert else colors.onSurface
    val text = when {
        session.link != LinkStatus.CONNECTED -> session.linkTitle()
        anemometer.level == Level.BAD -> anemometer.title
        else -> "Conectado"
    }
    Row(
        modifier = Modifier.fillMaxWidth().height(40.dp).background(if (wrong) colors.alert else colors.surface, RoundedCornerShape(10.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$text · ${if (session.isRecording) "Grabando" else "Sin grabar"}",
            modifier = Modifier.weight(1f).padding(start = 8.dp),
            color = ink,
            autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 16.sp, stepSize = 0.5.sp),
            fontWeight = FontWeight.Bold,
            lineHeight = 1.1.em,
            maxLines = 2,
        )
        StatusButton("Minimizar", onMinimize) { drawLine(ink, center.copy(x = 0f), center.copy(x = size.width), 4.dp.toPx()) }
        StatusButton("Cerrar", onClose) {
            drawLine(ink, Offset.Zero, Offset(size.width, size.height), 4.dp.toPx())
            drawLine(ink, Offset(size.width, 0f), Offset(0f, size.height), 4.dp.toPx())
        }
    }
}

/** Dibujados, y no íconos: el panel vive en una ventana aparte, y así no depende de nada más. */
@Composable
private fun StatusButton(name: String, onClick: () -> Unit, icon: DrawScope.() -> Unit) = Box(
    modifier = Modifier
        .size(46.dp, 40.dp)
        .clickable(role = Role.Button, onClick = onClick)
        .semantics { contentDescription = name },
    contentAlignment = Alignment.Center,
) { Canvas(Modifier.size(18.dp), icon) }

/** El botón chico: sigue avisando si algo anda mal. */
@Composable
private fun Minimized(session: BoatSession, frame: Modifier, onRestore: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val wrong = session.hasProblem()
    Column(frame.clickable(role = Role.Button, onClick = onRestore)) {
        SimulatedBanner(session.source)
        Text(
            text = "Kailua",
            modifier = Modifier.background(if (wrong) colors.alert else colors.surface, RoundedCornerShape(10.dp)).padding(14.dp),
            color = if (wrong) colors.onAlert else colors.onSurface,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
    }
}

private fun BoatSession.hasProblem() = link != LinkStatus.CONNECTED || failsToRecord || anemometerText().level == Level.BAD
