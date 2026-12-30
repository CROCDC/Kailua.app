package app.kailua.core.domain.sim

import app.kailua.core.domain.normalize180
import app.kailua.core.domain.normalize360
import app.kailua.core.nmea.GeoPoint
import app.kailua.core.nmea.NmeaWriter
import java.time.LocalDateTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Un segundo de navegación simulada. Ángulos y unidades como en `BoatState`. */
data class SimulatedSecond(
    val timeUtc: LocalDateTime,
    val position: GeoPoint,
    val sogKnots: Double,
    val cogDeg: Double,
    val twsKnots: Double,
    val twaDeg: Double,
    val twdDeg: Double,
    val awsKnots: Double,
    val awaDeg: Double,
    val sails: String,
) {
    /** Las frases que mandarían los equipos en ese segundo. */
    fun nmea(): List<String> = buildList {
        add(NmeaWriter.rmc(timeUtc, position, sogKnots, cogDeg))
        add(NmeaWriter.mwv(Math.round(normalize360(awaDeg)).toInt() % 360, awsKnots / KNOTS_PER_MPS))
        if (timeUtc.second % 2 == 0) add(NmeaWriter.xdr(24.5, 1013.2)) else add(NmeaWriter.xdrHumidity(64))
    }

    private companion object {
        const val KNOTS_PER_MPS = 3600.0 / 1852.0
    }
}

/**
 * Navegación inventada pero coherente: el viento tiene rachas y borneos, y el barco acelera,
 * vira, trasluchea y cambia de velas.
 *
 * Su polar es SINTÉTICA. No describe al Bries 27 ni puede mezclarse con la referencia real.
 */
class BoatSimulator(
    private var timeUtc: LocalDateTime,
    seed: Int = 27,
) {
    private data class Leg(val twaDeg: Double, val seconds: Int, val sails: String, val power: Double)

    private val legs = listOf(
        Leg(45.0, 180, "Mayor y génova 1", 1.0),
        Leg(-45.0, 180, "Mayor y génova 1", 1.0),
        Leg(90.0, 120, "Mayor y génova 2", 0.9),
        Leg(150.0, 150, "Mayor y spinnaker", 1.15),
        Leg(-150.0, 150, "Mayor y spinnaker", 1.15),
        Leg(-90.0, 120, "Mayor y génova 1", 1.0),
    )
    private val random = Random(seed)
    private var second = 0
    private var gust = 0.0
    private var position = GeoPoint(-34.40, -58.40)
    private var speed = 0.0
    private var heading = normalize360(BASE_TWD - legs.first().twaDeg)

    fun next(): SimulatedSecond {
        val leg = currentLeg()
        gust = gust * 0.95 + random.nextDouble(-0.5, 0.5)
        val tws = 11 + 2 * wave(380) + gust
        val twd = normalize360(BASE_TWD + 10 * wave(700) + 3 * wave(90))

        val wanted = normalize180(twd - leg.twaDeg - heading)
        heading = normalize360(heading + wanted.coerceIn(-TURN_DEG_PER_S, TURN_DEG_PER_S))
        val twa = normalize180(twd - heading)
        speed += (syntheticSpeed(tws, twa) * leg.power - speed) / INERTIA_S
        speed = min(speed, HULL_SPEED)
        advance()

        val twaRad = Math.toRadians(twa)
        val x = tws * cos(twaRad) + speed
        val y = tws * sin(twaRad)
        return SimulatedSecond(
            timeUtc, position, speed, heading, tws, twa, twd,
            awsKnots = hypot(x, y), awaDeg = Math.toDegrees(atan2(y, x)), sails = leg.sails,
        ).also {
            second++
            timeUtc = timeUtc.plusSeconds(1)
        }
    }

    private fun currentLeg(): Leg {
        var left = second % legs.sumOf { it.seconds }
        return legs.first { leg -> (left < leg.seconds).also { if (!it) left -= leg.seconds } }
    }

    private fun wave(periodS: Int) = sin(2 * PI * second / periodS)

    /** Polar sintética: nada en contra del viento, máxima de través, menos en popa. */
    private fun syntheticSpeed(tws: Double, twa: Double): Double {
        val angle = abs(twa)
        val shape = if (angle < 30) 0.0 else 0.55 + 0.45 * sin(Math.toRadians((angle - 30) * 1.2).coerceAtMost(PI))
        return HULL_SPEED * shape * min(1.0, tws / 12)
    }

    private fun advance() {
        val miles = speed / 3600
        val course = Math.toRadians(heading)
        position = GeoPoint(
            latitude = position.latitude + miles * cos(course) / 60,
            longitude = position.longitude + miles * sin(course) / 60 / cos(Math.toRadians(position.latitude)),
        )
    }

    private companion object {
        const val BASE_TWD = 150.0
        const val HULL_SPEED = 6.5
        const val INERTIA_S = 12.0
        const val TURN_DEG_PER_S = 6.0
    }
}
