package app.kailua.core.data.logs

import app.kailua.core.data.WallClock
import app.kailua.core.domain.logs.AppLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.io.IOException
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Dos archivos: el actual y el anterior. Al llenarse el actual pasa a ser el anterior, así
 * nunca ocupan más de dos veces [maxBytes].
 */
internal class FileAppLog(
    private val dir: File,
    private val clock: WallClock,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val maxBytes: Long = 1_000_000,
) : AppLog {
    private val current = File(dir, "kailua-app.txt")
    private val previous = File(dir, "kailua-app-anterior.txt")

    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes.asStateFlow()

    /** Se abre y se cierra en cada una: si Android mata la app, lo escrito queda. */
    @Synchronized
    override fun event(text: String) {
        try {
            dir.mkdirs()
            if (current.length() > maxBytes) current.renameTo(previous)
            current.appendText("${TIME.withZone(zone).format(clock.instant())} $text\n")
        } catch (_: IOException) {
            // Sin lugar en el equipo: no hay dónde anotarlo.
        }
        _changes.update { it + 1 }
    }

    override fun error(text: String, cause: Throwable) = event("ERROR $text\n${cause.stackTraceToString().trimEnd()}")

    /** El actual primero. */
    fun files(): List<File> = listOf(current, previous).filter { it.exists() }

    /** El nombre no puede sacar de la carpeta. */
    fun file(name: String): File = File(dir, File(name).name)

    private companion object {
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
    }
}
