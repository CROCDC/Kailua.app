package app.kailua.core.data.source

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import javax.net.SocketFactory

/**
 * Sockets atados a la WiFi. La red del gateway no tiene internet y, sin esto, Android puede
 * mandar la conexión por datos móviles.
 *
 * Usa la WiFi a la que ya está conectado el equipo. No sirve pedir una red puntual con
 * `WifiNetworkSpecifier`: esa conexión es privada de la app y dejaría afuera a Navionics.
 */
internal fun wifiSockets(context: Context): Flow<SocketFactory?> = callbackFlow {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    var current: Network? = null
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            current = network
            trySend(network.socketFactory)
        }

        override fun onLost(network: Network) {
            if (network == current) {
                current = null
                trySend(null)
            }
        }
    }
    trySend(null)
    val request = NetworkRequest.Builder()
        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        .build()
    manager.requestNetwork(request, callback)
    awaitClose { manager.unregisterNetworkCallback(callback) }
}
