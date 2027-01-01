package app.kailua.core.data.update

import app.kailua.core.domain.logs.AppLog
import app.kailua.core.domain.update.Release
import app.kailua.core.domain.update.ReleaseRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject

/** Dónde está descripta la última publicación, en orden: si una no contesta, la siguiente. Las pone el módulo `app`. */
data class ReleaseAddresses(val all: List<String>)

/** Las versiones publicadas en GitHub. */
internal class GithubReleaseRepository @Inject constructor(
    private val addresses: ReleaseAddresses,
    private val log: AppLog,
) : ReleaseRepository {

    override suspend fun latest(): Release? = withContext(Dispatchers.IO) {
        val causes = mutableListOf<Exception>()
        for (address in addresses.all) {
            try {
                newestApk(download(address))?.let { return@withContext it }
            } catch (e: IOException) {
                causes += e // sin internet, que a bordo es lo normal
            } catch (e: JSONException) {
                causes += e
            }
        }
        if (causes.isNotEmpty()) log.event("No se pudo buscar una versión nueva: ${causes.joinToString("; ")}")
        null
    }

    private fun download(address: String): String {
        val connection = URL(address).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode} de ${connection.url.host}")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    /** El build viaja en el nombre del archivo: `kailua-74.apk`. */
    private fun newestApk(json: String): Release? {
        val assets = JSONObject(json).getJSONArray("assets")
        return (0 until assets.length()).map(assets::getJSONObject).mapNotNull { asset ->
            val build = APK_NAME.matchEntire(asset.getString("name"))?.groupValues?.get(1)?.toIntOrNull()
            build?.let {
                val digest = asset.optString("digest").takeIf { it.startsWith(SHA256) }?.removePrefix(SHA256)
                Release(it, asset.getString("browser_download_url"), digest)
            }
        }.maxByOrNull { it.build }
    }

    private companion object {
        const val TIMEOUT_MS = 10_000
        const val SHA256 = "sha256:"
        val APK_NAME = Regex("""kailua-(\d+)\.apk""")
    }
}
