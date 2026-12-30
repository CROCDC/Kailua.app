package app.kailua.core.data.river

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Lee una dirección de internet, o falla con [IOException]. */
fun interface Internet {
    suspend fun read(address: String): String
}

/**
 * A bordo el equipo está en la WiFi del gateway, que no tiene internet, y Android puede seguir usándola igual. Si la red en
 * uso no llega a internet, esto pide los datos móviles solo para la descarga: lo del barco sigue por la WiFi.
 */
internal class PhoneInternet(context: Context) : Internet {

    private val manager = context.getSystemService(ConnectivityManager::class.java)

    override suspend fun read(address: String): String {
        val current = manager.activeNetwork?.takeIf {
            manager.getNetworkCapabilities(it)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        }
        return if (current != null) download(current, address) else overMobileData { download(it, address) }
    }

    private suspend fun overMobileData(action: suspend (Network) -> String): String {
        val found = CompletableDeferred<Network>()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                found.complete(network)
            }
        }
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        manager.requestNetwork(request, callback)
        try {
            return action(withTimeoutOrNull(MOBILE_DATA_MS) { found.await() } ?: throw IOException("sin internet"))
        } finally {
            manager.unregisterNetworkCallback(callback)
        }
    }

    private suspend fun download(network: Network, address: String): String = withContext(Dispatchers.IO) {
        readText(network.openConnection(URL(address)) as HttpURLConnection)
    }

    private companion object {
        const val MOBILE_DATA_MS = 10_000L
    }
}

internal fun readText(connection: HttpURLConnection): String {
    try {
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("User-Agent", "Kailua")
        if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode}")
        return connection.inputStream.bufferedReader().use { it.readText() }
    } finally {
        connection.disconnect()
    }
}

private const val TIMEOUT_MS = 15_000
