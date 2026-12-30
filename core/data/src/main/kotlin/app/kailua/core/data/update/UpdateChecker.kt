package app.kailua.core.data.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject

/**
 * La versión instalada y dónde preguntar por la nueva. Lo pone el módulo `app`.
 *
 * @property releaseApi la dirección de la API de GitHub que describe la última publicación.
 * @property releasePage la misma publicación, para abrirla en el navegador.
 */
data class InstalledVersion(
    val name: String,
    val build: Int,
    val commit: String,
    val releaseApi: String,
    val releasePage: String,
)

sealed interface UpdateStatus {
    data class Available(val build: Int, val url: String) : UpdateStatus
    data object UpToDate : UpdateStatus

    /** No se pudo averiguar, que no es lo mismo que estar al día. */
    data object Unknown : UpdateStatus
}

/** Pregunta en GitHub si hay un APK más nuevo que el instalado. */
class UpdateChecker @Inject constructor(private val installed: InstalledVersion) {

    suspend fun check(): UpdateStatus = withContext(Dispatchers.IO) {
        try {
            val newest = newestApk(download(installed.releaseApi))
            when {
                newest == null -> UpdateStatus.Unknown
                newest.build > installed.build -> newest
                else -> UpdateStatus.UpToDate
            }
        } catch (_: IOException) {
            UpdateStatus.Unknown // sin internet, que a bordo es lo normal
        } catch (_: JSONException) {
            UpdateStatus.Unknown
        }
    }

    private fun download(address: String): String {
        val connection = URL(address).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode}")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    /** El build viaja en el nombre del archivo: `kailua-74.apk`. */
    private fun newestApk(json: String): UpdateStatus.Available? {
        val assets = JSONObject(json).getJSONArray("assets")
        return (0 until assets.length()).map(assets::getJSONObject).mapNotNull { asset ->
            val build = APK_NAME.matchEntire(asset.getString("name"))?.groupValues?.get(1)?.toIntOrNull()
            build?.let { UpdateStatus.Available(it, asset.getString("browser_download_url")) }
        }.maxByOrNull { it.build }
    }

    private companion object {
        const val TIMEOUT_MS = 10_000
        val APK_NAME = Regex("""kailua-(\d+)\.apk""")
    }
}
