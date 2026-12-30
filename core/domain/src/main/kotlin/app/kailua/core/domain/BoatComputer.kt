package app.kailua.core.domain

import app.kailua.core.nmea.ApparentWind
import app.kailua.core.nmea.Atmosphere
import app.kailua.core.nmea.NmeaSentence
import app.kailua.core.nmea.OtherSentence
import app.kailua.core.nmea.PositionFix

/**
 * Junta las frases y calcula el [BoatState]. Inmutable.
 *
 * Guarda el dato crudo y deriva al consultar: cambiar la alineación del anemómetro corrige
 * también lo que ya llegó.
 */
data class BoatComputer(
    val source: DataSource,
    private val winds: List<Timed<ApparentWind>> = emptyList(),
    private val fixes: List<Timed<PositionFix>> = emptyList(),
    private val temperatureC: Measurement<Double>? = null,
    private val humidityPercent: Measurement<Double>? = null,
    private val pressureHpa: Measurement<Double>? = null,
) {
    data class Timed<T>(val atMs: Long, val value: T)

    fun accept(sentence: NmeaSentence, nowMs: Long): BoatComputer = when (sentence) {
        is ApparentWind -> copy(winds = winds.within(GUST_MS, nowMs) + Timed(nowMs, sentence))
        is PositionFix -> copy(fixes = fixes.within(SMOOTHING_MS, nowMs) + Timed(nowMs, sentence))
        is Atmosphere -> copy(
            temperatureC = sentence.temperatureC?.let { measured(it, nowMs) } ?: temperatureC,
            humidityPercent = sentence.humidityPercent?.let { measured(it, nowMs) } ?: humidityPercent,
            pressureHpa = sentence.pressureHpa?.let { measured(it, nowMs) } ?: pressureHpa,
        )
        is OtherSentence -> this
    }

    /** @param alignmentDeg lo que hay que sumarle al ángulo medido si el sensor quedó girado. */
    fun stateAt(nowMs: Long, alignmentDeg: Double = 0.0): BoatState {
        val wind = winds.lastOrNull()?.takeIf { nowMs - it.atMs < Expiry.EXPIRED_MS }
        val fix = fixes.lastOrNull()?.takeIf { nowMs - it.atMs < Expiry.EXPIRED_MS }
        val sog = fix?.value?.sogKnots
        val estimate = if (wind != null && sog != null) estimateTrueWind(nowMs, alignmentDeg) else null
        // Una estimación es tan vieja como el más viejo de los datos de los que sale.
        fun estimated(value: Double?) = value?.let {
            Measurement(it, minOf(wind!!.atMs, fix!!.atMs), source, Quality.ESTIMATED)
        }
        fun ofWind(value: Double?) = value?.let { measured(it, wind!!.atMs) }

        return BoatState(
            nowMs = nowMs,
            gpsTimeUtc = fix?.value?.timeUtc?.let { measured(it, fix.atMs) },
            position = fix?.value?.position?.let { measured(it, fix.atMs) },
            sog = sog?.let { measured(it, fix.atMs) },
            cog = fix?.value?.cogDeg?.let { measured(it, fix.atMs) },
            awa = ofWind(wind?.value?.angleDeg?.let { normalize180(it + alignmentDeg) }),
            aws = ofWind(wind?.value?.speedKnots),
            awsMean = ofWind(wind?.let { winds.within(MEAN_MS, nowMs).map { it.value.speedKnots }.average() }),
            awsGust = ofWind(wind?.let { winds.within(GUST_MS, nowMs).maxOf { it.value.speedKnots } }),
            tws = estimated(estimate?.speedKnots),
            twa = estimated(estimate?.angleDeg),
            twd = estimated(estimate?.directionDeg),
            vmg = estimated(estimate?.vmgKnots),
            temperatureC = temperatureC?.takeUnless { it.isExpired(nowMs) },
            humidityPercent = humidityPercent?.takeUnless { it.isExpired(nowMs) },
            pressureHpa = pressureHpa?.takeUnless { it.isExpired(nowMs) },
        )
    }

    private fun estimateTrueWind(nowMs: Long, alignmentDeg: Double): TrueWind {
        val recentWinds = winds.within(SMOOTHING_MS, nowMs).map { it.value }
        val recentFixes = fixes.within(SMOOTHING_MS, nowMs).map { it.value }
        // Sin ángulo solo si no hay viento aparente, y entonces el ángulo no pesa en la cuenta.
        val awa = meanAngle(recentWinds.mapNotNull { it.angleDeg }) ?: 0.0
        return trueWind(
            awaDeg = normalize180(awa + alignmentDeg),
            awsKnots = recentWinds.map { it.speedKnots }.average(),
            sogKnots = recentFixes.mapNotNull { it.sogKnots }.average(),
            cogDeg = meanAngle(recentFixes.mapNotNull { it.cogDeg }),
        )
    }

    private fun <T : Any> measured(value: T, atMs: Long) = Measurement(value, atMs, source)

    private fun <T> List<Timed<T>>.within(windowMs: Long, nowMs: Long) = filter { nowMs - it.atMs < windowMs }

    companion object {
        const val SMOOTHING_MS = 10_000L
        const val MEAN_MS = 60_000L
        const val GUST_MS = 120_000L
    }
}
