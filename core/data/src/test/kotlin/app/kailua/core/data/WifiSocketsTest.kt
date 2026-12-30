package app.kailua.core.data

import android.app.Application
import android.net.ConnectivityManager
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetwork
import javax.net.SocketFactory

@RunWith(RobolectricTestRunner::class)
class WifiSocketsTest {

    @Test
    fun `los sockets siguen a la wifi`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val manager = shadowOf(app.getSystemService(ConnectivityManager::class.java))
        val seen = mutableListOf<SocketFactory?>()
        val job = launch { NetworkModule.boatNetwork(app).sockets().take(3).toList(seen) }
        while (manager.networkCallbacks.isEmpty()) yield()
        val network = ShadowNetwork.newInstance(7)
        manager.networkCallbacks.single().run {
            onAvailable(network)
            onLost(ShadowNetwork.newInstance(8)) // otra red: no es la nuestra
            onLost(network)
        }
        job.join()
        assertEquals(listOf(false, true, false), seen.map { it != null })
        assertTrue("queda desregistrado", manager.networkCallbacks.isEmpty())
    }
}
