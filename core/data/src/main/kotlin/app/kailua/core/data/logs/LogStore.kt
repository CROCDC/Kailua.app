package app.kailua.core.data.logs

import app.kailua.core.data.WallClock
import app.kailua.core.domain.logs.LogFile
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.ZoneId
import java.time.format.DateTimeFormatter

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

    /** Del más nuevo al más viejo. */
    fun list(): List<LogFile> = dir.listFiles { file -> file.extension in setOf("txt", "csv") }.orEmpty()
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
            .first { !it.exists() }

    private companion object {
        val NAME_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")
    }
}
