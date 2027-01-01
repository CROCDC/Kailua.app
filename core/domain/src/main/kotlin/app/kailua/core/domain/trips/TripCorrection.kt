package app.kailua.core.domain.trips

import kotlin.math.abs

/**
 * Una corrección de lo que se marcó en una salida. Solo cambia lo que nombra: los demás toques quedan con la
 * hora que tenían, al segundo.
 */
sealed interface TripCorrection {
    fun applyTo(trip: Trip, events: List<TripEvent>): List<TripEvent>

    /** Lo que se arma de a poco, eligiendo el momento. */
    sealed interface Placed : TripCorrection {
        val atMs: Long
        fun movedTo(atMs: Long): Placed
    }

    /**
     * En [atMs] cambiaron las velas, el motor o los dos, y quedaron así hasta el próximo cambio de cada uno: el que
     * faltó izar al salir queda izado en todo lo que sigue, aunque en el medio se haya prendido y apagado el motor.
     *
     * @property sails null es que siguieron como venían. Igual [engine].
     * @property originalMs el cambio que se corrige, si ya estaba: ver [RigChange.atMs]. Null agrega uno.
     */
    data class Change(
        override val atMs: Long,
        val sails: Sails? = null,
        val engine: EngineUse? = null,
        val originalMs: Long? = null,
    ) : Placed {
        constructor(change: RigChange) : this(change.atMs, change.sails, change.engine, originalMs = change.atMs)

        override fun movedTo(atMs: Long) = copy(atMs = atMs)

        /** Cómo queda la salida en [atMs] si se guarda. */
        fun preview(record: TripRecord): Preview {
            val (until, after) = applyTo(record.trip, record.events).rigChanges(record.trip.startedMs).partition { it.atMs <= atMs }
            return Preview(
                rig = until.fold(Rig()) { rig, change -> rig + change },
                sailsUntilMs = after.firstOrNull { it.sails != null }?.atMs,
                engineUntilMs = after.firstOrNull { it.engine != null }?.atMs,
            )
        }

        override fun applyTo(trip: Trip, events: List<TripEvent>): List<TripEvent> {
            val known = events.tidy(trip)
            val others = (if (originalMs == null) known else known.withoutManeuver(originalMs, trip)).filterNot {
                // Dos respuestas para el mismo minuto no pueden ser: vale la corrección.
                abs(it.atMs - atMs) < SAME_CHANGE_MS &&
                    (it is TripEvent.SailsChanged && sails != null || it is TripEvent.EngineChanged && engine != null)
            }
            val added = listOfNotNull(
                sails?.let { TripEvent.SailsChanged(atMs, it) },
                engine?.let { TripEvent.EngineChanged(atMs, it.engine, it.powerPercent) },
            )
            // Salir a motor y sin velas es lo que se entiende si no se marcó nada.
            return (others + if (atMs == trip.startedMs) added.filter { Rig() + it != Rig() } else added).tidy(trip)
        }
    }

    /**
     * @property rig las velas y el motor, los corregidos y los que siguen como venían.
     * @property sailsUntilMs cuándo vuelven a cambiar las velas. Null es nunca. Igual [engineUntilMs].
     */
    data class Preview(val rig: Rig, val sailsUntilMs: Long?, val engineUntilMs: Long?)

    /** En ese momento no cambió nada: sigue como venía. Cómo salió no se puede sacar. */
    data class RemoveChange(val atMs: Long) : TripCorrection {
        override fun applyTo(trip: Trip, events: List<TripEvent>) =
            if (atMs == trip.startedMs) events else events.tidy(trip).withoutManeuver(atMs, trip).tidy(trip)
    }

    /** @property original la que se corrige. Null agrega una. */
    data class Note(override val atMs: Long, val text: String, val original: TripEvent.Note? = null) : Placed {
        override fun movedTo(atMs: Long) = copy(atMs = atMs)

        override fun applyTo(trip: Trip, events: List<TripEvent>) =
            ((if (original == null) events else events - original) + TripEvent.Note(atMs, text.trim())).sortedBy { it.atMs }
    }

    data class RemoveNote(val note: TripEvent.Note) : TripCorrection {
        override fun applyTo(trip: Trip, events: List<TripEvent>) = events - note
    }

    /** Vuelve a lo que había. Si después se marcó otra cosa, no hace nada: deshacer no puede perder lo nuevo. */
    data class Undo(val corrected: List<TripEvent>, val previous: List<TripEvent>) : TripCorrection {
        override fun applyTo(trip: Trip, events: List<TripEvent>) = if (events == corrected) previous else events
    }
}

/**
 * Dónde se puede poner [placed]. Uno que ya estaba, entre el cambio anterior y el que sigue, sin pisarlos; uno nuevo
 * o una nota, en cualquier parte. Cómo salió no se mueve.
 */
fun TripAnalysis.room(placed: TripCorrection.Placed): LongRange {
    val startMs = record.trip.startedMs
    if (placed !is TripCorrection.Change) return startMs..endMs
    val index = stages.indexOfFirst { it.fromMs == placed.originalMs }
    if (index < 0) return minOf(startMs + SAME_CHANGE_MS, endMs).let { it..maxOf(it, endMs - SAME_CHANGE_MS) }
    val stage = stages[index]
    if (index == 0) return startMs..startMs
    return stages[index - 1].fromMs + SAME_CHANGE_MS..maxOf(stage.fromMs, stage.toMs - SAME_CHANGE_MS)
}

/** Saca los toques de una maniobra, los mismos que junta [rigChanges]. */
private fun List<TripEvent>.withoutManeuver(atMs: Long, trip: Trip) = filterNot { it !is TripEvent.Note && it.isPartOf(atMs, trip) }

private fun TripEvent.isPartOf(maneuverMs: Long, trip: Trip) =
    atMs - maneuverMs < SAME_CHANGE_MS && (atMs >= maneuverMs || maneuverMs == trip.startedMs)

/**
 * En orden, y sin los toques que no cambiaron nada. En la lista de cambios no están: si quedaran, al corregir lo de
 * antes volverían a valer, y la corrección duraría menos de lo que se ve.
 */
private fun List<TripEvent>.tidy(trip: Trip): List<TripEvent> {
    val changes = rigChanges(trip.startedMs)
    return sortedBy { it.atMs }.filter { event ->
        when (event) {
            is TripEvent.SailsChanged -> changes.any { it.sails != null && event.isPartOf(it.atMs, trip) }
            is TripEvent.EngineChanged -> changes.any { it.engine != null && event.isPartOf(it.atMs, trip) }
            is TripEvent.Note -> true
        }
    }
}
