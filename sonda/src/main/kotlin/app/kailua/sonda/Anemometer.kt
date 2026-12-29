package app.kailua.sonda

import app.kailua.core.nmea.ApparentWind
import app.kailua.core.nmea.Atmosphere
import kotlin.math.abs

/** Lo que el anemómetro demostró desde que empezó la prueba. */
data class Anemometer(
    val sawWind: Boolean = false,
    val maxKnots: Double = 0.0,
    val firstAngleDeg: Double? = null,
    val directionMoved: Boolean = false,
    val invalidWindMs: Long? = null,
    val temperatureC: Reading<Double>? = null,
    val humidityPercent: Reading<Double>? = null,
    val pressureHpa: Reading<Double>? = null,
) {
    val measuresSpeed: Boolean get() = maxKnots > 0

    fun withWind(wind: ApparentWind): Anemometer {
        val first = firstAngleDeg ?: wind.angleDeg
        val angle = wind.angleDeg
        return copy(
            sawWind = true,
            maxKnots = maxOf(maxKnots, wind.speedKnots),
            firstAngleDeg = first,
            directionMoved = directionMoved ||
                (first != null && angle != null && angleBetween(first, angle) >= MOVED_DEG),
        )
    }

    /** El equipo reparte las magnitudes en dos frases: cada una pisa solo lo que trae. */
    fun withAir(air: Atmosphere, nowMs: Long): Anemometer = copy(
        temperatureC = air.temperatureC?.let { Reading(it, nowMs) } ?: temperatureC,
        humidityPercent = air.humidityPercent?.let { Reading(it, nowMs) } ?: humidityPercent,
        pressureHpa = air.pressureHpa?.let { Reading(it, nowMs) } ?: pressureHpa,
    )

    fun checks(): List<Pair<String, Boolean>> = listOf(
        "Llega el viento" to sawWind,
        "Mide la velocidad" + (if (measuresSpeed) " (máximo ${decimal(maxKnots)} kn)" else "") to measuresSpeed,
        "Cambia la dirección" to directionMoved,
        "Llegan temperatura, humedad y presión" to
            (temperatureC != null && humidityPercent != null && pressureHpa != null),
    )

    private companion object {
        /** Más que el temblor de un sensor quieto. */
        const val MOVED_DEG = 10.0
    }
}

enum class AnemometerStatus(val title: String, val hint: String, val level: Level) {
    NO_LINK("Todavía no se sabe", "Falta la conexión con el gateway.", Level.UNKNOWN),
    WAITING("Escuchando…", "Unos segundos.", Level.UNKNOWN),
    NO_DATA("No llega nada", "La conexión está, pero sin datos de ningún equipo.", Level.BAD),
    NO_SIGNAL("No hay señal", "Sin viento: revisá la red (KC2W) o el anemómetro", Level.BAD),
    AIR_ONLY("Falta el viento", "Llegan los datos del aire, pero no los de viento.", Level.BAD),
    INVALID("Dato no válido", "El anemómetro manda viento, pero avisa que no sirve.", Level.BAD),
    CALM("Conectado, marca 0", "Para confirmar que mide hace falta algo de viento.", Level.PARTIAL),
    STEADY("Mide la velocidad", "Falta ver que cambie la dirección. Con viento firme puede tardar.", Level.PARTIAL),
    WORKING("Funciona", "Llega el viento, mide la velocidad y cambia la dirección.", Level.GOOD),
    ;

    enum class Level { UNKNOWN, BAD, PARTIAL, GOOD }
}

val ProbeState.anemometerStatus: AnemometerStatus
    get() = when {
        status != LinkStatus.CONNECTED -> AnemometerStatus.NO_LINK
        wind.current(nowMs) != null -> when {
            !anemometer.measuresSpeed -> AnemometerStatus.CALM
            !anemometer.directionMoved -> AnemometerStatus.STEADY
            else -> AnemometerStatus.WORKING
        }
        nowMs - connectedMs < Reading.EXPIRED_MS -> AnemometerStatus.WAITING
        anemometer.invalidWindMs?.let { nowMs - it < Reading.EXPIRED_MS } == true -> AnemometerStatus.INVALID
        anemometer.temperatureC.current(nowMs) != null || anemometer.humidityPercent.current(nowMs) != null ->
            AnemometerStatus.AIR_ONLY
        linesPerSecond > 0 -> AnemometerStatus.NO_SIGNAL
        else -> AnemometerStatus.NO_DATA
    }

/** "45° estribor". A proa y a popa no hay banda. */
fun sideLabel(angleDeg: Double): String {
    val degrees = Math.round(angleDeg).toInt() % 360
    return when {
        degrees == 0 || degrees == 180 -> "$degrees°"
        degrees < 180 -> "$degrees° estribor"
        else -> "${360 - degrees}° babor"
    }
}

private fun angleBetween(a: Double, b: Double): Double = abs((a - b + 540) % 360 - 180)
