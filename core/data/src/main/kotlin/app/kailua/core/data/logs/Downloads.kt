package app.kailua.core.data.logs

import android.content.ContentResolver
import android.content.ContentValues
import android.os.Environment
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import app.kailua.core.domain.logs.LogFile
import java.io.File
import java.io.IOException
import javax.inject.Inject

/** La carpeta Descargas del equipo. */
internal class Downloads @Inject constructor(private val resolver: ContentResolver) {

    /** Copia el archivo. Si algo falla, no deja una copia a medias. */
    @Throws(IOException::class)
    fun save(file: File, mimeType: String = LogFile(file.name, file.length(), file.lastModified()).mimeType) {
        val details = ContentValues().apply {
            put(MediaColumns.DISPLAY_NAME, file.name)
            put(MediaColumns.MIME_TYPE, mimeType)
            put(MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, details)
            ?: throw IOException("Descargas no disponible")
        try {
            val output = resolver.openOutputStream(uri) ?: throw IOException("No se pudo abrir Descargas")
            output.use { target -> file.inputStream().use { it.copyTo(target) } }
            resolver.update(uri, ContentValues().apply { put(MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: IOException) {
            resolver.delete(uri, null, null)
            throw e
        }
    }
}
