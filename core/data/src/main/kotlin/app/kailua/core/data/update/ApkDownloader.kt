package app.kailua.core.data.update

import android.content.Context
import app.kailua.core.domain.update.Release
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.DigestInputStream
import java.security.MessageDigest
import javax.inject.Inject

/** Baja el APK a la memoria interna, donde ninguna otra app lo puede cambiar, y comprueba que llegó entero. */
internal class ApkDownloader(private val dir: File) {

    @Inject
    constructor(@ApplicationContext context: Context) : this(File(context.cacheDir, "actualizacion"))

    @Throws(IOException::class)
    suspend fun download(release: Release, onProgress: (percent: Int) -> Unit): File = withContext(Dispatchers.IO) {
        val target = File(dir, "kailua-${release.build}.apk")
        // Cada vez que se abre la app se la pide: mientras no se instale, no gastar datos en bajarla de nuevo.
        if (release.sha256 != null && target.exists() && target.sha256() == release.sha256) return@withContext target
        dir.deleteRecursively()
        dir.mkdirs()
        val connection = URL(release.url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode}")
            val total = connection.contentLengthLong
            val digest = MessageDigest.getInstance("SHA-256")
            var done = 0L
            var shown = -1
            target.outputStream().use { output ->
                connection.inputStream.use { input ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    while (true) {
                        ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        done += read
                        val percent = if (total > 0) (done * 100 / total).toInt() else 0
                        if (percent != shown) onProgress(percent)
                        shown = percent
                    }
                }
            }
            if (total >= 0 && done != total) throw IOException("la descarga llegó incompleta")
            val actual = digest.hex()
            if (release.sha256 != null && release.sha256 != actual) {
                target.delete()
                throw IOException("la descarga llegó dañada")
            }
            target
        } finally {
            connection.disconnect()
        }
    }

    private fun File.sha256(): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_BYTES)
        DigestInputStream(inputStream(), digest).use { input ->
            while (input.read(buffer) >= 0) { /* leerlo alcanza: la huella se calcula al pasar */ }
        }
        return digest.hex()
    }

    private fun MessageDigest.hex() = digest().joinToString("") { "%02x".format(it) }

    private companion object {
        const val TIMEOUT_MS = 20_000
        const val BUFFER_BYTES = 64 * 1024
    }
}
