package app.kailua.core.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import app.kailua.core.data.river.readText
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.delay
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

@RunWith(RobolectricTestRunner::class)
class PhoneInternetTest {

    private val app = RuntimeEnvironment.getApplication()
    private val manager = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private fun validated(on: Boolean) {
        val capabilities = ShadowNetworkCapabilities.newInstance()
        if (on) shadowOf(capabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        shadowOf(manager).setNetworkCapabilities(manager.activeNetwork, capabilities)
    }

    @Test
    fun `si la red en uso llega a internet, no pide otra`() {
        validated(true)
        runBlocking { runCatching { NetworkModule.internet(app).read("https://localhost:1/") } }
        assertEquals(0, shadowOf(manager).networkCallbacks.size)
    }

    @Test
    fun `en la WiFi del barco pide los datos moviles, y los suelta`() = runBlocking {
        validated(false)
        val job = launch { runCatching { NetworkModule.internet(app).read("https://localhost:1/") } }
        withTimeout(5_000) { while (shadowOf(manager).networkCallbacks.isEmpty()) delay(10) }
        shadowOf(manager).networkCallbacks.single().onAvailable(manager.activeNetwork!!)
        withTimeout(5_000) { job.join() }
        assertTrue(shadowOf(manager).networkCallbacks.isEmpty())
    }

    @Test
    fun `una respuesta que no es la buena es una falla`() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse(body = "hola"))
            server.enqueue(MockResponse(code = 429))
            fun read() = readText(URL(server.url("/").toString()).openConnection() as HttpURLConnection)
            assertEquals("hola", read())
            assertEquals("Kailua", server.takeRequest().headers["User-Agent"])
            assertThrows(IOException::class.java) { read() }
        }
    }
}
