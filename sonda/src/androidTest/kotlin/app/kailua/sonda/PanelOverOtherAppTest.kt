package app.kailua.sonda

import android.content.Intent
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.ServerSocket
import javax.net.SocketFactory
import kotlin.concurrent.thread

/** En un Android de verdad: servicio, permiso y panel encima de otra app. */
@RunWith(AndroidJUnit4::class)
class PanelOverOtherAppTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val app = instrumentation.targetContext.applicationContext as SondaApp
    private val server = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))

    @Before
    fun setUp() {
        device.executeShellCommand("appops set ${app.packageName} SYSTEM_ALERT_WINDOW allow")
        app.sockets = { flowOf(SocketFactory.getDefault()) }
        thread(isDaemon = true) {
            runCatching {
                val out = server.accept().getOutputStream()
                while (true) {
                    out.write("\$WIMWV,45,R,6.2,M,A*0B\r\n".toByteArray())
                    Thread.sleep(200)
                }
            }
        }
    }

    @After
    fun tearDown() {
        SondaService.stop(app)
        server.close()
    }

    @Test
    fun elPanelSigueVivoSobreLosAjustes() {
        // Con la app adelante, como la va a arrancar una persona: Android no deja iniciar
        // un servicio en primer plano desde atrás.
        app.startActivity(
            Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        assertTrue(device.wait(Until.hasObject(By.pkg(app.packageName)), TIMEOUT))
        instrumentation.runOnMainSync { SondaService.start(app, "127.0.0.1", server.localPort) }

        app.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        assertTrue(device.wait(Until.hasObject(By.pkg("com.android.settings")), TIMEOUT))

        assertNotNull(device.wait(Until.findObject(By.text("12,1 kn 45°")), TIMEOUT))
        device.findObject(By.text("Minimizar")).click()
        assertNotNull(device.wait(Until.findObject(By.text("Kailua")), TIMEOUT))
        assertEquals("los Ajustes siguen adelante", "com.android.settings", device.currentPackageName)
    }

    private companion object {
        const val TIMEOUT = 15_000L
    }
}
