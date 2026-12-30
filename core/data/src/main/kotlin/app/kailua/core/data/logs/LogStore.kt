package app.kailua.core.data.logs

import app.kailua.core.data.RawLine
import app.kailua.core.data.WallClock
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.Writer
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class LogFile(val file: File, val bytes: Long, val modifiedMs: Long) {
    val name: String get() = file.name
}

/** Los registros de NMEA crudo guardados en el equipo, uno por conexión. */
class LogStore(
    private val dir: File,
    private val clock: WallClock,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    fun create(): OpenLog {
        dir.mkdirs()
        val name = "nmea-${NAME_TIME.withZone(zone).format(clock.instant())}"
        return OpenLog(freeFile(name), LINE_TIME.withZone(zone))
    }

    /** Del más nuevo al más viejo. */
    fun list(): List<LogFile> = dir.listFiles { file -> file.extension == "txt" }.orEmpty()
        .map { LogFile(it, it.length(), it.lastModified()) }
        .sortedByDescending { it.modifiedMs }

    fun delete(log: LogFile) {
        log.file.delete()
    }

    /** Guarda un registro de otra app para poder reproducirlo. */
    @Throws(IOException::class)
    fun import(name: String, input: InputStream): File {
        dir.mkdirs()
        val clean = name.substringBeforeLast('.').replace(Regex("[^\\w-]+"), "_").take(60).ifBlank { "registro" }
        val target = freeFile("importado-$clean")
        try {
            target.outputStream().use { input.copyTo(it) }
        } catch (e: IOException) {
            target.delete()
            throw e
        }
        return target
    }

    private fun freeFile(name: String): File =
        generateSequence(1) { it + 1 }
            .map { File(dir, if (it == 1) "$name.txt" else "$name-$it.txt") }
            .first { !it.exists() }

    private companion object {
        val NAME_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")
        val LINE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
    }
}

/** El registro en curso. Escribe cada línea en el momento: si se corta la energía, no se pierde. */
class OpenLog(val file: File, private val time: DateTimeFormatter) : Closeable {
    private val writer: Writer? = try {
        file.bufferedWriter()
    } catch (_: IOException) {
        null
    }

    /** Si el equipo se queda sin lugar se pierde el registro, no la conexión. */
    fun append(line: RawLine) = quietly {
        writer?.write("${time.format(line.time)} ${line.text}\n")
        writer?.flush()
    }

    override fun close() = quietly { writer?.close() }

    private fun quietly(action: () -> Unit) = try {
        action()
    } catch (_: IOException) {
        // Ver append.
    }
}
