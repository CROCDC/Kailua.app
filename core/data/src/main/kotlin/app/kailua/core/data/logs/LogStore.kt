package app.kailua.core.data.logs

import app.kailua.core.data.WallClock
import app.kailua.core.domain.logs.LogFile
import app.kailua.core.domain.logs.recordingFileNames
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.zip.GZIPOutputStream

/**
 * Los registros guardados en el equipo. Sabe cuáles se están grabando: esos no se comprimen ni se
 * borran, porque se seguiría escribiendo en un archivo que ya no está.
 */
internal class LogStore(
    private val dir: File,
    private val clock: WallClock,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    /** Los que se están grabando. */
    private val open = mutableSetOf<String>()

    /** Comprimir y borrar, de a uno: si no, un borrado en el medio volvería comprimido. */
    private val stored = Any()
    private val _changes = MutableStateFlow(0)

    /** Cambia cada vez que cambia lo guardado, para que la lista no quede vieja. */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    /** Dos archivos con la misma hora en el nombre: `nmea-…txt` y `datos-…csv`. */
    fun record(): Recording = synchronized(open) {
        dir.mkdirs()
        val started = LocalDateTime.ofInstant(clock.instant(), zone)
        val (raw, track) = generateSequence(1) { it + 1 }
            .map { copy -> recordingFileNames(started, copy).map { File(dir, it) } }
            .first { files -> files.all(::isFree) }
        val names = setOf(raw.name, track.name)
        // Anotados antes de que existan: nadie los puede ver sin saber que se están grabando.
        open += names
        Recording(raw, track, zone) { finished(names) }
    }.also { changed() }

    private fun finished(names: Set<String>) {
        synchronized(open) { open -= names }
        changed()
    }

    private fun isOpen(file: File) = synchronized(open) { file.name in open }

    /** El NMEA crudo ocupa 2 MB por hora, y comprimido la quinta parte. */
    fun compressFinished() {
        val raw = dir.listFiles { file -> file.name.startsWith("nmea-") && file.extension == "txt" }
        // De a uno, para no hacer esperar a quien quiera borrar o grabar.
        for (file in raw.orEmpty()) if (compress(file)) changed()
    }

    /** Uno ya grabado no se vuelve a abrir: alcanza con mirarlo al empezar. */
    private fun compress(file: File): Boolean = synchronized(stored) {
        if (isOpen(file) || !file.exists()) return false
        val partial = File(dir, "${file.name}.partial")
        try {
            GZIPOutputStream(partial.outputStream()).use { output -> file.inputStream().use { it.copyTo(output) } }
            partial.setLastModified(file.lastModified())
            // Recién con el comprimido entero en su lugar se borra el original.
            partial.renameTo(File(dir, "${file.name}.gz")) && file.delete()
        } catch (_: IOException) {
            partial.delete() // sin lugar: queda como estaba
            false
        }
    }

    /** Del más nuevo al más viejo. */
    fun list(): List<LogFile> = dir.listFiles { file -> file.extension in setOf("txt", "csv", "gz") }.orEmpty()
        .map(::describe)
        .sortedByDescending { it.modifiedMs }

    /**
     * El nombre no puede sacar de la carpeta. Si mientras estaba en pantalla se comprimió, es el
     * comprimido: con el nombre viejo no se encontraría nada.
     */
    fun file(log: LogFile): File {
        val asked = File(dir, File(log.name).name)
        val compressed = File(dir, "${asked.name}.gz")
        return if (!asked.exists() && compressed.exists()) compressed else asked
    }

    /** El que se está grabando no se borra: primero hay que terminarlo. */
    fun delete(log: LogFile) {
        val deleted = synchronized(stored) { file(log).let { !isOpen(it) && it.delete() } }
        if (deleted) changed()
    }

    /** Guarda un registro de otra app para poder reproducirlo. */
    @Throws(IOException::class)
    fun import(name: String, input: InputStream): LogFile {
        dir.mkdirs()
        val clean = name.substringBeforeLast('.').replace(Regex("[^\\w-]+"), "_").take(60).ifBlank { "registro" }
        val target = generateSequence(1) { it + 1 }
            .map { File(dir, if (it == 1) "importado-$clean.txt" else "importado-$clean-$it.txt") }
            .first(::isFree)
        try {
            target.outputStream().use { input.copyTo(it) }
        } catch (e: IOException) {
            target.delete()
            throw e
        }
        changed()
        return describe(target)
    }

    private fun describe(file: File) = LogFile(file.name, file.length(), file.lastModified())

    private fun isFree(file: File) = !file.exists() && !File(dir, "${file.name}.gz").exists()

    private fun changed() = _changes.update { it + 1 }
}
