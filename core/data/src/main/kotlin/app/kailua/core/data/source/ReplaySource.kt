package app.kailua.core.data.source

import app.kailua.core.domain.SourceEvent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.BufferedReader
import java.io.File
import java.util.zip.GZIPInputStream

/**
 * Reproduce un registro con el ritmo original. Entiende los de la app y los que exportan otras,
 * que ponen su propio prefijo antes de cada frase. Termina cuando termina el archivo.
 */
internal fun replaySource(file: File, io: CoroutineDispatcher): Flow<SourceEvent> = flow {
    emit(SourceEvent.Connected)
    var previousMs: Long? = null
    file.openText().use { reader ->
        while (true) {
            val line = reader.readLine() ?: break
            val start = line.indexOfFirst { it == '$' || it == '!' }
            if (start < 0) continue
            val atMs = arrivalMs(line.substring(0, start))
            delay(pause(previousMs, atMs))
            previousMs = atMs
            emit(SourceEvent.Line(line.substring(start)))
        }
    }
}.flowOn(io)

/** Comprimido o no: se fija en el contenido, porque uno importado puede llamarse de cualquier forma. */
private fun File.openText(): BufferedReader {
    val input = inputStream().buffered()
    input.mark(2)
    val compressed = input.read() == 0x1f && input.read() == 0x8b
    input.reset()
    return (if (compressed) GZIPInputStream(input) else input).bufferedReader()
}

private fun pause(previousMs: Long?, atMs: Long?): Long = when {
    atMs == null -> UNTIMED_PAUSE_MS
    previousMs == null -> 0
    // Si pasó la medianoche, la hora vuelve a empezar.
    else -> Math.floorMod(atMs - previousMs, DAY_MS).coerceAtMost(MAX_PAUSE_MS)
}

/** La hora del día que traiga el prefijo, en milisegundos. */
private fun arrivalMs(prefix: String): Long? {
    val (hours, minutes, seconds, fraction) = TIME.find(prefix)?.destructured ?: return null
    return ((hours.toLong() * 60 + minutes.toLong()) * 60 + seconds.toLong()) * 1000 +
        fraction.padEnd(3, '0').toLong()
}

private val TIME = Regex("""(\d{2}):(\d{2}):(\d{2})(?:[.,](\d{1,3}))?""")
private const val DAY_MS = 24 * 3600 * 1000L

/** Las 6 frases por segundo medidas a bordo. */
private const val UNTIMED_PAUSE_MS = 160L

/** Alcanza para que los datos se vean vencer sin esperar un corte de una hora. */
private const val MAX_PAUSE_MS = 10_000L
