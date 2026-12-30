package app.kailua.core.data.logs

import app.kailua.core.data.WallClock
import app.kailua.core.domain.logs.LogFile
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.GZIPOutputStream

/** Los registros guardados en el equipo. */
internal class LogStore(
    private val dir: File,
    private val clock: WallClock,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    /** Dos archivos con la misma hora en el nombre: `nmea-…txt` y `datos-…csv`. */
    fun record(): Recording {
        dir.mkdirs()
        val time = NAME_TIME.withZone(zone).format(clock.instant())
        return Recording(freeFile("nmea-$time", "txt"), freeFile("datos-$time", "csv"), zone)
    }

    /** El NMEA crudo ocupa 2 MB por hora, y comprimido la quinta parte. */
    fun compressFinished(recording: Set<String>) {
        val finished = dir.listFiles { file -> file.name.startsWith("nmea-") && file.extension == "txt" && file.name !in recording }
        for (file in finished.orEmpty()) {
            val partial = File(dir, "${file.name}.partial")
            try {
                GZIPOutputStream(partial.outputStream()).use { output -> file.inputStream().use { it.copyTo(output) } }
                partial.setLastModified(file.lastModified())
                // Recién con el comprimido entero en su lugar se borra el original.
                if (partial.renameTo(File(dir, "${file.name}.gz"))) file.delete()
            } catch (_: IOException) {
                partial.delete() // sin lugar: queda como estaba
            }
        }
    }

    /** Del más nuevo al más viejo. */
    fun list(): List<LogFile> = dir.listFiles { file -> file.extension in setOf("txt", "csv", "gz") }.orEmpty()
        .map(::describe)
        .sortedByDescending { it.modifiedMs }

    /** El nombre no puede sacar de la carpeta. */
    fun file(log: LogFile): File = File(dir, File(log.name).name)

    fun delete(log: LogFile) {
        file(log).delete()
    }

    /** Guarda un registro de otra app para poder reproducirlo. */
    @Throws(IOException::class)
    fun import(name: String, input: InputStream): LogFile {
        dir.mkdirs()
        val clean = name.substringBeforeLast('.').replace(Regex("[^\\w-]+"), "_").take(60).ifBlank { "registro" }
        val target = freeFile("importado-$clean", "txt")
        try {
            target.outputStream().use { input.copyTo(it) }
        } catch (e: IOException) {
            target.delete()
            throw e
        }
        return describe(target)
    }

    private fun describe(file: File) = LogFile(file.name, file.length(), file.lastModified())

    private fun freeFile(name: String, extension: String): File =
        generateSequence(1) { it + 1 }
            .map { File(dir, if (it == 1) "$name.$extension" else "$name-$it.$extension") }
            .first { !it.exists() && !File(dir, "${it.name}.gz").exists() }

    private companion object {
        val NAME_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")
    }
}
