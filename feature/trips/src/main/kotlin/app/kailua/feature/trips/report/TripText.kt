package app.kailua.feature.trips.report

import app.kailua.core.domain.DataSource
import app.kailua.core.domain.meanAngle
import app.kailua.core.domain.normalize180
import app.kailua.core.domain.trips.Engine
import app.kailua.core.domain.trips.Rig
import app.kailua.core.domain.trips.TrackPoint
import app.kailua.core.domain.trips.TripAnalysis
import app.kailua.core.domain.trips.TripEvent
import app.kailua.core.domain.trips.averageOrNull
import app.kailua.core.ui.duration
import app.kailua.feature.trips.fullDayText
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * La salida entera en texto simple, para dársela a una IA: primero qué es cada cosa y de dónde sale, que los números
 * solos no dicen, y después los datos en tablas. No va segundo por segundo, porque no entraría en ninguna.
 */
internal fun TripAnalysis.toText(): Sequence<String> = sequence {
    val trip = record.trip
    val step = TEXT_STEPS_MS.first { durationMs / it < MOST_ROWS || it == TEXT_STEPS_MS.last() }
    val every = duration(step)
    yield("# Salida del velero Kailua: ${fullDayText(trip.startedMs).lowercase()}")
    yield("")
    if (trip.source != DataSource.LIVE) {
        yield("ATENCIÓN: es SIMULADA, la inventó la app. No es una navegada de verdad.")
        yield("")
    }
    yield("## Cómo leer los datos")
    yield("- Horas locales (UTC${OFFSET.format(trip.startedMs.local())}). Velocidades en nudos, distancias en millas náuticas, ángulos en grados. Decimales con punto.")
    yield("- sog y cog: velocidad y rumbo sobre el fondo, del GPS. El barco no tiene corredera ni compás.")
    yield("- aws y awa: viento aparente, medido por el anemómetro. El ángulo es desde la proa: negativo por babor, positivo por estribor.")
    yield("- tws, twd y twa: viento real, su dirección (de dónde viene) y su ángulo desde la proa. Son ESTIMADOS con el sog y el cog: la corriente y el abatimiento los corren. vmg, lo mismo: positivo contra el viento, negativo a favor.")
    yield("- Las velas y el motor los marcó una persona, y la potencia del motor es a ojo. Si no está, no se marcó.")
    yield("- Las velas de proa se enrollan: «Génova 1 al 50 %» es que había la mitad desenrollada, también a ojo. Sin porcentaje, iba entera.")
    yield("- Vacío es que no hay dato.")
    yield("")
    yield("## Resumen")
    yield("- Empezó: ${trip.startedMs.moment()}")
    yield(if (trip.endedMs == null) "- Todavía no terminó. Último dato: ${endMs.moment()}" else "- Terminó: ${endMs.moment()}")
    yield("- Duración: ${duration(durationMs)}")
    yield("- Distancia: ${summary.miles.text(1)} mn")
    yield("- Solo a vela: ${duration(summary.sailingMs)}")
    yield("- Con algún motor: ${duration(summary.engineMs)}")
    if (summary.gapMs > 0) yield("- Sin datos: ${duration(summary.gapMs)}")
    summary.averageSogKnots?.let { yield("- Velocidad media: ${it.text(1)} kn") }
    summary.maxSogKnots?.let { yield("- Velocidad máxima, sostenida 10 segundos: ${it.text(1)} kn") }
    summary.minTwsKnots?.let { yield("- Viento real estimado: de ${it.text(1)} a ${summary.maxTwsKnots.text(1)} kn, sin contar el 5 % más flojo ni el 5 % más fuerte") }
    ais?.let { yield("- AIS: escuchó hasta ${it.maxHeard} barcos a la vez y emitió ${it.sent} veces") }
    yield("")
    table("Velas y motor, cada vez que cambiaron", "desde,hasta,velas,motor,potencia_pct,millas,sog_media_kn,tws_est_kn,twd_est") {
        stages.map { stage ->
            listOf(stage.fromMs.moment(), stage.toMs.moment()) + stage.rig.cells() +
                listOf(stage.miles.text(1), stage.averageSogKnots.text(1), stage.averageTwsKnots.text(1), course(stage.windDirectionDeg))
        }
    }
    table("Notas", "hora,nota") {
        record.events.filterIsInstance<TripEvent.Note>().map { listOf(it.atMs.moment(), it.text.replace('\n', ' ')) }
    }
    table("Tramos estables: al menos un minuto a vela sin cambiar de rumbo ni de velocidad", "desde,segundos,velas,tws_est_kn,twa_est,sog_kn,vmg_est_kn") {
        legs.map { leg ->
            listOf(
                leg.fromMs.moment(), leg.seconds.toString(), leg.sails.label, leg.twsKnots.text(1), leg.twaDeg.text(0),
                leg.sogKnots.text(1), leg.vmgKnots.text(1),
            )
        }
    }
    table(
        "Registro, cada $every. Promedios de cada intervalo, que empieza a esa hora; los _max son el mayor. Si falta uno, no hubo datos",
        "hora,latitud,longitud,sog_kn,sog_max_kn,cog,aws_kn,awa,tws_est_kn,tws_est_max_kn,twd_est,twa_est,velas,motor,potencia_pct",
    ) { track.groupBy { it.sample.atMs / step * step }.map { (fromMs, points) -> listOf(fromMs.moment(step)) + cells(points) } }
}

/** Una tabla en CSV con su título. Sin nada que decir, no está. */
private suspend fun SequenceScope<String>.table(title: String, header: String, rows: () -> List<List<String>>) {
    val lines = rows().ifEmpty { return }
    yield("## $title")
    yield(header)
    for (line in lines) yield(line.joinToString(",") { it.csv() })
    yield("")
}

private fun TripAnalysis.cells(points: List<TrackPoint>): List<String> {
    val position = points.firstNotNullOfOrNull { it.sample.position }
    val sogs = points.mapNotNull { it.sogKnots }
    val winds = points.mapNotNull { it.trueWind }
    return listOf(
        position?.latitude.text(5), position?.longitude.text(5), sogs.averageOrNull().text(1), sogs.maxOrNull().text(1),
        course(meanAngle(points.mapNotNull { it.sample.cogDeg })),
        points.mapNotNull { it.sample.awsKnots }.averageOrNull().text(1), side(points.mapNotNull(::awaDeg)),
        winds.map { it.speedKnots }.averageOrNull().text(1), winds.maxOfOrNull { it.speedKnots }.text(1),
        course(meanAngle(winds.mapNotNull { it.directionDeg })), side(winds.mapNotNull { it.angleDeg }),
    ) + points.last().rig.cells()
}

/** De 0 a 359. */
private fun course(degrees: Double?): String = degrees?.let { (it.roundToInt() % 360).toString() }.orEmpty()

/** De −180 a 180. */
private fun side(anglesDeg: List<Double>): String = meanAngle(anglesDeg)?.let(::normalize180).text(0)

private fun Rig.cells(): List<String> = listOf(
    sails.label,
    when (engine) {
        null -> "apagado"
        Engine.INBOARD -> "motor"
        Engine.OUTBOARD -> "fuera de borda"
    },
    powerPercent?.toString().orEmpty(),
)

private fun Long.local(): ZonedDateTime = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault())

/** Los segundos, solo si hacen falta para distinguir un renglón del otro. */
private fun Long.moment(stepMs: Long = MINUTE_MS): String = (if (stepMs < MINUTE_MS) SECOND else MINUTE).format(local())

private fun Double?.text(decimals: Int): String = this?.let { "%.${decimals}f".format(Locale.US, it) }.orEmpty().let { if (it == "-0") "0" else it }

private fun String.csv(): String = if (any { it in ",\"\n" }) "\"${replace("\"", "\"\"")}\"" else this

private const val MINUTE_MS = 60_000L
private val MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
private val SECOND = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
private val OFFSET = DateTimeFormatter.ofPattern("xxx")

/** Con esto hasta la más larga anda por las 50.000 letras, y una IA la lee entera. */
private const val MOST_ROWS = 400
private val TEXT_STEPS_MS = listOf(10_000L, 30_000, 60_000, 120_000, 300_000, 600_000, 900_000, 1_800_000, 3_600_000, 21_600_000, 86_400_000)
