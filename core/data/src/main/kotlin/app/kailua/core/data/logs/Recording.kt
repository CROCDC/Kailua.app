package app.kailua.core.data.logs

import app.kailua.core.domain.BoatState
import app.kailua.core.domain.Measurement
import app.kailua.core.domain.RawLine
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.Writer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Una grabación: todo lo que llegó, y una planilla con un renglón por segundo.
 *
 * @param onClose avisa que ya no se escribe más en estos archivos.
 */
internal class Recording(rawFile: File, trackFile: File, zone: ZoneId, private val onClose: () -> Unit = {}) : Closeable {
    private val files: Set<String> = setOf(rawFile.name, trackFile.name)
    private val raw = LineWriter(rawFile)
    private val track = LineWriter(trackFile).apply { write(TRACK_COLUMNS.joinToString(",") { it.first }) }
    private val lineTime = LINE_TIME.withZone(zone)
    private val rowTime = ROW_TIME.withZone(zone)
    private var inGap = true

    /** Lo que de verdad se está guardando: vacío si el equipo se quedó sin lugar. */
    val saved: Set<String> get() = if (raw.works && track.works) files else emptySet()

    fun append(line: RawLine) = raw.write("${lineTime.format(line.time)} ${line.text}")

    /** Sin ningún dato deja un solo renglón vacío: marca el hueco sin llenar el archivo. */
    fun append(time: Instant, boat: BoatState) {
        val values = TRACK_COLUMNS.drop(1).map { it.second(boat) }
        val empty = values.all { it.isEmpty() }
        if (!empty || !inGap) track.write((listOf(rowTime.format(time)) + values).joinToString(","))
        inGap = empty
    }

    override fun close() {
        raw.close()
        track.close()
        onClose()
    }

    private companion object {
        val LINE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
        val ROW_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX")
    }
}

/** Punto decimal y separado por comas. Vacío es que en ese segundo el dato no era válido. */
private val TRACK_COLUMNS: List<Pair<String, (BoatState) -> String>> = listOf(
    "hora" to { "" },
    "latitud" to { it.fresh(it.position)?.latitude.text(6) },
    "longitud" to { it.fresh(it.position)?.longitude.text(6) },
    "sog_kn" to { it.fresh(it.sog).text(1) },
    "cog_grados" to { it.fresh(it.cog).text(1) },
    "aws_kn" to { it.fresh(it.aws).text(1) },
    "awa_grados" to { it.fresh(it.awa).text(0) },
    "tws_est_kn" to { it.fresh(it.tws).text(1) },
    "twa_est_grados" to { it.fresh(it.twa).text(0) },
    "twd_est_grados" to { it.fresh(it.twd).text(0) },
    "vmg_est_kn" to { it.fresh(it.vmg).text(1) },
    "temperatura_c" to { it.fresh(it.temperatureC).text(1) },
    "humedad_pct" to { it.fresh(it.humidityPercent).text(0) },
    "presion_hpa" to { it.fresh(it.pressureHpa).text(1) },
)

private fun <T : Any> BoatState.fresh(measurement: Measurement<T>?): T? = measurement?.takeUnless(::isStale)?.value

private fun Double?.text(decimals: Int): String = this?.let { "%.${decimals}f".format(Locale.US, it) }.orEmpty()

/** Baja cada renglón al disco en el momento: si se corta la energía, no se pierde. */
private class LineWriter(file: File) : Closeable {
    private val writer: Writer? = try {
        file.bufferedWriter()
    } catch (_: IOException) {
        null
    }

    @Volatile
    var works = writer != null
        private set

    /** Si el equipo se queda sin lugar se pierde el registro, no la conexión. */
    fun write(line: String) {
        works = writer != null && quietly {
            writer.write("$line\n")
            writer.flush()
        }
    }

    override fun close() {
        quietly { writer?.close() }
    }

    private fun quietly(action: () -> Unit): Boolean = try {
        action()
        true
    } catch (_: IOException) {
        false
    }
}
