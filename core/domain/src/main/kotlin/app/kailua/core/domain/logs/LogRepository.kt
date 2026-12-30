package app.kailua.core.domain.logs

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

/** Los registros guardados. Bloquea: llamar fuera del hilo de la pantalla. */
interface LogRepository {
    /** Del más nuevo al más viejo. */
    fun list(): List<LogFile>
    fun delete(log: LogFile)

    /** Lo copia a la carpeta Descargas. */
    @Throws(IOException::class)
    fun download(log: LogFile)

    /** Guarda acá un archivo de otra app, dado por su URI, para poder reproducirlo. */
    @Throws(IOException::class)
    fun import(uri: String): LogFile

    /** La URI con la que otra app puede leerlo. */
    fun shareUri(log: LogFile): String
}
