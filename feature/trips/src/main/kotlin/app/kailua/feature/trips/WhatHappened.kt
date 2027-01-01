package app.kailua.feature.trips

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kailua.core.domain.trips.Rig
import app.kailua.core.domain.trips.SAME_CHANGE_MS
import app.kailua.core.domain.trips.TripAnalysis
import app.kailua.core.domain.trips.TripCorrection
import app.kailua.core.domain.trips.TripEvent
import app.kailua.core.domain.trips.TripStage
import app.kailua.core.domain.trips.room
import app.kailua.core.ui.KailuaIcons
import app.kailua.core.ui.QuietButton
import app.kailua.core.ui.decimal
import app.kailua.core.ui.duration
import app.kailua.core.ui.knots

/** Cómo se corrige una salida: [edit] abre, mueve o deja un cambio o una nota, y [save] lo guarda. */
internal data class Correcting(
    val edit: (TripCorrection.Placed?) -> Unit,
    val save: (TripCorrection) -> Unit,
    val undo: () -> Unit,
)

/**
 * La salida de corrido: cómo salió, cada vez que cambiaron las velas o el motor, y las notas. Terminada, cada
 * renglón se toca para corregirlo. En curso no, porque se marca navegando.
 */
@Composable
internal fun WhatHappened(analysis: TripAnalysis, canUndo: Boolean, correcting: Correcting) {
    val record = analysis.record
    val ended = record.trip.endedMs != null
    val moments = remember(analysis) {
        (analysis.stages.map(::StageMoment) + record.events.filterIsInstance<TripEvent.Note>().map(::NoteMoment)).sortedBy { it.atMs }
    }
    Column {
        moments.forEachIndexed { index, moment ->
            if (index > 0) HorizontalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.outlineVariant)
            MomentRow(moment, onClick = { correcting.edit(moment.correction()) }.takeIf { ended })
        }
    }
    if (!ended) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val atMs = remember(analysis) { analysis.likelyMissing() }
        QuietButton("Agregar un cambio", Modifier.weight(1f), KailuaIcons.Sailboat) { correcting.edit(TripCorrection.Change(atMs)) }
        QuietButton("Agregar una nota", Modifier.weight(1f), KailuaIcons.Pencil) { correcting.edit(TripCorrection.Note(atMs, "")) }
    }
    if (canUndo) QuietButton("Deshacer lo último", icon = KailuaIcons.Undo, onClick = correcting.undo)
}

/** Un renglón de la salida. */
private sealed interface Moment {
    val atMs: Long
    val title: String
    val detail: String?
    fun correction(): TripCorrection.Placed
}

private class StageMoment(private val stage: TripStage) : Moment {
    override val atMs get() = stage.fromMs
    override val title get() = stage.rig.title()
    override val detail get() = listOfNotNull(
        duration(stage.toMs - stage.fromMs),
        "${decimal(stage.miles)} mn",
        stage.averageSogKnots?.let(::knots),
    ).joinToString(" · ")

    override fun correction() = TripCorrection.Change(stage.change)
}

private class NoteMoment(private val note: TripEvent.Note) : Moment {
    override val atMs get() = note.atMs
    override val title get() = "«${note.text}»"
    override val detail get() = null
    override fun correction() = TripCorrection.Note(note.atMs, note.text, original = note)
}

@Composable
private fun MomentRow(moment: Moment, onClick: (() -> Unit)?) = Row(
    modifier = Modifier
        .fillMaxWidth()
        .then(if (onClick == null) Modifier.semantics(mergeDescendants = true) {} else Modifier.clickable(onClickLabel = "Corregir", role = Role.Button, onClick = onClick))
        .heightIn(min = 60.dp)
        .padding(vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(14.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val colors = MaterialTheme.colorScheme
    Text(hour(moment.atMs), Modifier.widthIn(min = 46.dp), style = MaterialTheme.typography.titleMedium)
    Column(Modifier.weight(1f)) {
        Text(moment.title, style = MaterialTheme.typography.titleMedium)
        moment.detail?.let { Text(it, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
    }
    if (onClick != null) Icon(KailuaIcons.Pencil, contentDescription = null, Modifier.size(24.dp), tint = colors.primary)
}

/** `Mayor y Génova 1 + motor al 50 %`, `A motor`. */
internal fun Rig.title(): String =
    if (!engineOn && !sails.isUp) "Sin velas ni motor" else label.replaceFirstChar { it.uppercase() }.keepPercents()

/** El `%` no se separa de su número. */
internal fun String.keepPercents(): String = replace(" %", "\u00A0%")

/** La mitad del rato más largo sin cambios: si falta algo, lo más probable es que falte ahí. */
internal fun TripAnalysis.likelyMissing(): Long {
    val longest = stages.maxBy { it.toMs - it.fromMs }
    return ((longest.fromMs + longest.toMs) / 2).wholeMinute().coerceIn(room(TripCorrection.Change(0)))
}

/** La hora se ve en minutos: elegir las 11:42 es elegir las 11:42 en punto. */
internal fun Long.wholeMinute(): Long = this / SAME_CHANGE_MS * SAME_CHANGE_MS
