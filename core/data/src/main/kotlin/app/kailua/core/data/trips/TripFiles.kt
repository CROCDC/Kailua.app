package app.kailua.core.data.trips

import android.content.Context
import androidx.core.content.FileProvider
import app.kailua.core.data.logs.Downloads
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.trips.Engine
import app.kailua.core.domain.trips.ExportedTrip
import app.kailua.core.domain.trips.GAP_MS
import app.kailua.core.domain.trips.TrackPoint
import app.kailua.core.domain.trips.Trip
import app.kailua.core.domain.trips.TripAnalysis
import app.kailua.core.domain.trips.TripEvent
import app.kailua.core.domain.trips.TripExport
import app.kailua.core.domain.trips.TripReport
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

/** Los archivos para llevarse una salida a otra parte. */
internal class TripFiles @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val downloads: Downloads,
    private val report: TripReport,
) {

    @Throws(IOException::class)
    suspend fun export(analysis: TripAnalysis, format: TripExport): ExportedTrip = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, DIR).apply { mkdirs() }
        val file = File(dir, analysis.record.trip.fileName(format))
        file.outputStream().buffered().use { out ->
            when (format) {
                TripExport.REPORT -> report.write(analysis, out)
                TripExport.GPX -> out.write(analysis.gpx())
                TripExport.SAMPLES -> out.write(analysis.samplesCsv())
                TripExport.POLAR -> out.write(analysis.legsCsv())
            }
        }
        downloads.save(file, format.mimeType)
        ExportedTrip(file.name, FileProvider.getUriForFile(context, "${context.packageName}.registros", file).toString(), format.mimeType)
    }

    private fun OutputStream.write(lines: Sequence<String>) = lines.forEach { write("$it\n".toByteArray()) }

    private fun Trip.fileName(format: TripExport): String {
        val time = NAME_TIME.format(Instant.ofEpochMilli(startedMs).atZone(ZoneId.systemDefault()))
        // Que lo inventado no se confunda con lo navegado tampoco fuera de la app.
        val simulated = if (source == DataSource.LIVE) "" else "-SIMULADO"
        return when (format) {
            TripExport.REPORT -> "salida-$time$simulated.pdf"
            TripExport.GPX -> "salida-$time$simulated.gpx"
            TripExport.SAMPLES -> "salida-$time$simulated.csv"
            TripExport.POLAR -> "tramos-$time$simulated.csv"
        }
    }

    private companion object {
        /** También está en `res/xml/registros.xml`. */
        const val DIR = "salidas"
        val NAME_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm")
    }
}

private fun TripAnalysis.gpx(): Sequence<String> = sequence {
    yield("""<?xml version="1.0" encoding="UTF-8"?>""")
    yield("""<gpx version="1.1" creator="Kailua" xmlns="http://www.topografix.com/GPX/1/1" xmlns:tp="$GARMIN" xmlns:k="$KAILUA">""")
    val points = track.filter { it.sample.position != null }
    for (event in record.events) {
        // Donde estaba el barco al marcarlo.
        val place = points.lastOrNull { it.sample.atMs <= event.atMs } ?: points.firstOrNull() ?: continue
        val position = place.sample.position!!
        yield("""<wpt lat="${position.latitude.text(6)}" lon="${position.longitude.text(6)}">""")
        yield("<time>${event.atMs.utc()}</time><name>${event.label().escaped()}</name></wpt>")
    }
    val name = if (record.trip.source == DataSource.LIVE) "Kailua" else "Kailua SIMULADO"
    yield("<trk><name>$name ${record.trip.startedMs.utc()}</name><trkseg>")
    var previousMs: Long? = null
    for (point in points) {
        val position = point.sample.position!!
        // Un hueco no se une con una línea que nadie navegó.
        if (previousMs != null && point.sample.atMs - previousMs > GAP_MS) yield("</trkseg><trkseg>")
        previousMs = point.sample.atMs
        yield(
            """<trkpt lat="${position.latitude.text(6)}" lon="${position.longitude.text(6)}">""" +
                "<time>${point.sample.atMs.utc()}</time>${point.extensions()}</trkpt>",
        )
    }
    yield("</trkseg></trk>")
    yield("</gpx>")
}

private const val GARMIN = "http://www.garmin.com/xmlschemas/TrackPointExtension/v2"
private const val KAILUA = "https://github.com/CROCDC/Kailua.app"

/** Velocidad y rumbo como los escribe Garmin, que es lo que más programas leen. Lo demás, propio. */
private fun TrackPoint.extensions(): String {
    fun tag(name: String, value: String) = if (value.isEmpty()) "" else "<$name>$value</$name>"
    val garmin = tag("tp:speed", sample.sogKnots?.let { it * METERS_PER_MILE / 3600 }.text(2)) + tag("tp:course", sample.cogDeg.text(1))
    val own = tag("k:aws_kn", sample.awsKnots.text(1)) + tag("k:awa_crudo_grados", sample.awaDeg.text(0)) +
        tag("k:tws_est_kn", trueWind?.speedKnots.text(1)) + tag("k:twa_est_grados", trueWind?.angleDeg.text(0)) +
        tag("k:twd_est_grados", trueWind?.directionDeg.text(0)) +
        tag("k:ais_barcos", sample.aisHeard?.toString().orEmpty()) + tag("k:ais_emitio", if (sample.aisSent != null) "si" else "")
    return tag("extensions", tag("tp:TrackPointExtension", garmin) + own)
}

private const val METERS_PER_MILE = 1852.0

private fun Engine?.csv() = when (this) {
    null -> "no"
    Engine.INBOARD -> "si"
    Engine.OUTBOARD -> "fuera de borda"
}

private fun TripAnalysis.samplesCsv(): Sequence<String> = sequence {
    yield("hora_utc,latitud,longitud,sog_kn,cog_grados,awa_crudo_grados,aws_kn,tws_est_kn,twa_est_grados,twd_est_grados,vmg_est_kn,velas,motor,ais_barcos_10_min,ais_emitio_latitud,ais_emitio_longitud,motor_potencia_por_ciento")
    for (point in track) {
        val sample = point.sample
        val wind = point.trueWind
        yield(
            listOf(
                sample.atMs.utc(), sample.position?.latitude.text(6), sample.position?.longitude.text(6),
                sample.sogKnots.text(1), sample.cogDeg.text(1), sample.awaDeg.text(0), sample.awsKnots.text(1),
                wind?.speedKnots.text(1), wind?.angleDeg.text(0), wind?.directionDeg.text(0), wind?.vmgKnots.text(1),
                point.rig.sails.label.csv(), point.rig.engine.csv(),
                sample.aisHeard?.toString().orEmpty(), sample.aisSent?.latitude.text(6), sample.aisSent?.longitude.text(6),
                point.rig.powerPercent?.toString().orEmpty(),
            ).joinToString(","),
        )
    }
}

/** Solo los tramos estables: es lo que sirve para armar una polar. */
private fun TripAnalysis.legsCsv(): Sequence<String> = sequence {
    yield("desde_utc,segundos,velas,tws_est_kn,twa_est_grados,sog_kn,vmg_est_kn")
    for (leg in legs) {
        yield(
            listOf(
                leg.fromMs.utc(), leg.seconds.toString(), leg.sails.label.csv(),
                leg.twsKnots.text(1), leg.twaDeg.text(0), leg.sogKnots.text(2), leg.vmgKnots.text(2),
            ).joinToString(","),
        )
    }
}

private fun TripEvent.label(): String = when (this) {
    is TripEvent.SailsChanged -> sails.label
    is TripEvent.EngineChanged -> engine?.let { it.label + (powerPercent?.let { percent -> " al $percent %" } ?: " encendido") } ?: "Motor apagado"
    is TripEvent.Note -> text
}

private fun Long.utc(): String = Instant.ofEpochMilli(this).toString()

private fun Double?.text(decimals: Int): String = this?.let { "%.${decimals}f".format(Locale.US, it) }.orEmpty()

private fun String.csv(): String = if (any { it in ",\"\n" }) "\"${replace("\"", "\"\"")}\"" else this

private fun String.escaped(): String =
    replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").filter { it >= ' ' || it == '\n' }
