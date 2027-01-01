package app.kailua.core.domain.trips

/**
 * Toques más seguidos que esto son la misma maniobra: primero la mayor, enseguida el génova, y el motor.
 * También es lo más fino que se corrige: la hora se ve en minutos.
 */
const val SAME_CHANGE_MS = 60_000L

/**
 * Un momento en que cambió el aparejo.
 *
 * @property sails cómo quedaron, o null si siguieron como venían. Igual [engine].
 */
data class RigChange(val atMs: Long, val sails: Sails? = null, val engine: EngineUse? = null)

/**
 * Un rato con el mismo aparejo, desde que cambió hasta el cambio que sigue.
 *
 * @property change el que lo empezó. El de la primera es cómo salió, con las velas y el motor.
 * @property averageTwsKnots el viento real estimado. Null si no se sabe. Igual [windDirectionDeg], de dónde vino.
 */
data class TripStage(
    val change: RigChange,
    val rig: Rig,
    val toMs: Long,
    val miles: Double,
    val averageSogKnots: Double?,
    val averageTwsKnots: Double?,
    val windDirectionDeg: Double?,
) {
    val fromMs: Long get() = change.atMs
}

/** Los cambios, maniobra por maniobra, y antes que nada cómo salió. Lo que se marcó y no cambió nada no está. */
fun List<TripEvent>.rigChanges(startedMs: Long): List<RigChange> {
    val start = Rig()
    val maneuvers = mutableListOf(RigChange(startedMs, start.sails, start.engineUse))
    for (event in sortedBy { it.atMs }) {
        val change = event.change() ?: continue
        val last = maneuvers.last()
        if (change.atMs - last.atMs < SAME_CHANGE_MS) {
            maneuvers[maneuvers.lastIndex] = last.copy(sails = change.sails ?: last.sails, engine = change.engine ?: last.engine)
        } else {
            maneuvers += change
        }
    }
    var rig = start + maneuvers.first()
    return maneuvers.take(1) + maneuvers.drop(1).mapNotNull { maneuver ->
        val change = maneuver.copy(sails = maneuver.sails.takeIf { it != rig.sails }, engine = maneuver.engine.takeIf { it != rig.engineUse })
        rig += change
        change.takeIf { it.sails != null || it.engine != null }
    }
}

internal operator fun Rig.plus(change: RigChange): Rig = Rig(
    sails = change.sails ?: sails,
    engine = if (change.engine == null) engine else change.engine.engine,
    powerPercent = if (change.engine == null) powerPercent else change.engine.powerPercent,
)

private fun TripEvent.change(): RigChange? = when (this) {
    is TripEvent.SailsChanged -> RigChange(atMs, sails = sails)
    is TripEvent.EngineChanged -> RigChange(atMs, engine = EngineUse(engine, powerPercent))
    is TripEvent.Note -> null
}

/** El primero de esa hora en adelante, o el tamaño si no hay. */
internal fun List<TrackPoint>.firstAt(atMs: Long): Int = binarySearch { if (it.sample.atMs < atMs) -1 else 1 }.inv()
