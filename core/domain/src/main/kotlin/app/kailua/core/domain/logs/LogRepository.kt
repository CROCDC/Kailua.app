package app.kailua.core.domain.logs

import kotlinx.coroutines.flow.StateFlow
import java.io.IOException

/** Un registro guardado en el equipo. El nombre lo identifica. */
data class LogFile(val name: String, val bytes: Long, val modifiedMs: Long) {
    /** La planilla ya está calculada: solo se reproduce el NMEA crudo. */
    val isTrack: Boolean get() = name.endsWith(".csv")

    val mimeType: String get() = when {
        isTrack -> "text/csv"
        name.endsWith(".gz") -> "application/gzip"
        else -> "text/plain"
    }
}

/** Archivos guardados que se pueden llevar. Bloquea: llamar fuera del hilo de la pantalla. */
interface LogFiles {
    /** Del más nuevo al más viejo. */
    fun list(): List<LogFile>

    /** Si después sigue en [list], no se pudo. */
    fun delete(log: LogFile)

    /** Lo copia a la carpeta Descargas. */
    @Throws(IOException::class)
    fun download(log: LogFile)

    /** La URI con la que otra app puede leerlo. */
    fun shareUri(log: LogFile): String
}

/** Lo que llegó de los instrumentos. */
interface LogRepository : LogFiles {
    /** Cambia cuando empieza o termina una grabación, y cuando se comprime, se importa o se borra algo. */
    val changes: StateFlow<Int>

    /** Guarda acá un archivo de otra app, dado por su URI, para poder reproducirlo. */
    @Throws(IOException::class)
    fun import(uri: String): LogFile
}
