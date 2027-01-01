package app.kailua.core.domain.trips

import app.kailua.core.domain.DataSource
import app.kailua.core.nmea.GeoPoint

/**
 * Una salida. Las horas son del equipo, en milisegundos desde 1970.
 *
 * @property endedMs null mientras está en curso.
 * @property source lo que no sea [DataSource.LIVE] nunca alimenta la polar.
 */
data class Trip(val id: Long, val startedMs: Long, val endedMs: Long?, val source: DataSource)

/**
 * Lo que midieron los equipos en un segundo. Null es que en ese segundo no era válido.
 *
 * @property awaDeg como lo mandó el anemómetro, de −180 a 180. La alineación se aplica al analizar:
 *   así corregirla arregla también las salidas viejas.
 * @property aisHeard los barcos escuchados en los últimos 10 minutos. Null si el AIS no mandó nada.
 * @property aisSent dónde dijo el AIS que estabas, si en ese segundo salió por radio.
 */
data class Sample(
    val atMs: Long,
    val position: GeoPoint? = null,
    val sogKnots: Double? = null,
    val cogDeg: Double? = null,
    val awaDeg: Double? = null,
    val awsKnots: Double? = null,
    val aisHeard: Int? = null,
    val aisSent: GeoPoint? = null,
)

/**
 * Las velas del barco se enrollan: la mayor va entera o por cuartos, a ojo. Se guarda por el nombre: no cambiarlos.
 *
 * @property percent cuánto hay desenrollado, de 100. Null en los rizos, que ya no se eligen: están en salidas viejas.
 */
enum class Mainsail(val label: String, val percent: Int?) {
    DOWN("Sin mayor", 0),
    FURLED_25("Mayor al 25 %", 25),
    FURLED_50("Mayor al 50 %", 50),
    FURLED_75("Mayor al 75 %", 75),
    FULL("Mayor", 100),
    REEF_1("1 rizo", null),
    REEF_2("2 rizos", null),
}

/**
 * @property headsail el nombre que le puso el usuario, o null si no hay ninguna.
 * @property headsailPercent cuánto hay desenrollado de ella, de 100, a ojo. Sin ninguna no dice nada, y queda en 100.
 */
data class Sails(val mainsail: Mainsail = Mainsail.DOWN, val headsail: String? = null, val headsailPercent: Int = WHOLE_SAIL) {
    val isUp: Boolean get() = mainsail != Mainsail.DOWN || headsail != null

    private val headsailLabel: String? get() = headsail?.let { if (headsailPercent == WHOLE_SAIL) it else "$it al $headsailPercent %" }

    val label: String get() =
        listOfNotNull(mainsail.label.takeIf { mainsail != Mainsail.DOWN }, headsailLabel).joinToString(" y ").ifEmpty { "Sin velas" }

    /** Otra de proa se abre entera: lo enrollado era de la que estaba. */
    fun withHeadsail(name: String?): Sails = Sails(mainsail, name)
}

const val WHOLE_SAIL = 100

/** Se usa de a uno. El fuera de borda suele ir junto con las velas. */
enum class Engine(val label: String) { INBOARD("Motor"), OUTBOARD("Fuera de borda") }

/**
 * Cómo va el motor.
 *
 * @property engine null es apagado.
 * @property powerPercent cuánto se le da, de 100: lo marca el usuario, ningún equipo lo mide. Null si no se marcó.
 */
data class EngineUse(val engine: Engine?, val powerPercent: Int? = null)

/** Lo que marca el usuario con un toque. */
sealed interface TripEvent {
    val atMs: Long

    data class SailsChanged(override val atMs: Long, val sails: Sails) : TripEvent
    /**
     * @property engine el que quedó en marcha, o null si se apagó.
     * @property powerPercent ver [EngineUse].
     */
    data class EngineChanged(override val atMs: Long, val engine: Engine?, val powerPercent: Int? = null) : TripEvent
    data class Note(override val atMs: Long, val text: String) : TripEvent
}

/** El aparejo en un momento. Se sale de la amarra a motor y sin velas. */
data class Rig(val sails: Sails = Sails(), val engine: Engine? = Engine.INBOARD, val powerPercent: Int? = null) {
    val engineOn: Boolean get() = engine != null
    val engineUse: EngineUse get() = EngineUse(engine, powerPercent)

    /** Solo a vela: lo que se anda con ayuda de un motor no dice nada del barco. */
    val isSailing: Boolean get() = !engineOn && sails.isUp

    val label: String get() = when {
        engine == null -> sails.label
        sails.isUp -> "${sails.label} + ${engine.label.lowercase()}"
        engine == Engine.INBOARD -> "a motor"
        else -> "con fuera de borda"
    } + if (engine != null && powerPercent != null) " al $powerPercent %" else ""

    operator fun plus(event: TripEvent): Rig = when (event) {
        is TripEvent.SailsChanged -> copy(sails = event.sails)
        is TripEvent.EngineChanged -> copy(engine = event.engine, powerPercent = event.powerPercent)
        is TripEvent.Note -> this
    }
}

val List<TripEvent>.rig: Rig get() = fold(Rig()) { rig, event -> rig + event }
