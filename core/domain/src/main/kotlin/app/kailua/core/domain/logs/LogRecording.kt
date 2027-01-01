package app.kailua.core.domain.logs

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/**
 * Una grabación: todo lo que llegó en una conexión y su planilla, que se guardan, se llevan y se
 * borran juntos. Un registro importado viene solo, y no se sabe cuándo empezó.
 *
 * @param started la hora del equipo cuando empezó, que es la que lleva el nombre de los archivos.
 */
data class LogRecording(val id: String, val files: List<LogFile>, val started: LocalDateTime? = null) {
    val bytes: Long get() = files.sumOf { it.bytes }

    /** La última vez que se le escribió: mientras se graba, recién. */
    val endedMs: Long get() = files.maxOf { it.modifiedMs }

    /** Lo que se puede reproducir. La planilla ya está calculada. */
    val nmea: LogFile? get() = files.firstOrNull { !it.isTrack }

    fun isIn(recording: Set<String>): Boolean = files.any { it.name in recording }
}

/** Junta los archivos de cada grabación. De la más nueva a la más vieja, y en cada una primero el NMEA. */
fun List<LogFile>.recordings(): List<LogRecording> =
    groupBy { stampOf(it.name)?.id ?: it.name }
        .map { (id, files) -> LogRecording(id, files.sortedBy { it.isTrack }, stampOf(files.first().name)?.started) }
        .sortedByDescending { it.endedMs }

/**
 * Cómo se llaman los dos archivos de una grabación: `nmea-2026-12-26_12-00-00.txt` y
 * `datos-2026-12-26_12-00-00.csv`. Si en ese segundo ya hubo otra, llevan `-2`.
 */
fun recordingFileNames(started: LocalDateTime, copy: Int = 1): List<String> {
    val stamp = NAME_TIME.format(started) + if (copy > 1) "-$copy" else ""
    return listOf("nmea-$stamp.txt", "datos-$stamp.csv")
}

private class Stamp(val id: String, val started: LocalDateTime)

/** Null si no es de una grabación: uno importado, o cualquier otro. */
private fun stampOf(name: String): Stamp? {
    val (time, copy) = RECORDED.matchEntire(name)?.destructured ?: return null
    return try {
        Stamp(time + copy, LocalDateTime.parse(time, NAME_TIME))
    } catch (_: DateTimeParseException) {
        null
    }
}

private val NAME_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")

/** El NMEA de una grabación terminada queda comprimido: `.txt.gz`. */
private val RECORDED = Regex("""(?:nmea|datos)-(\d{4}-\d{2}-\d{2}_\d{2}-\d{2}-\d{2})(-\d+)?\.(?:txt|csv)(?:\.gz)?""")
