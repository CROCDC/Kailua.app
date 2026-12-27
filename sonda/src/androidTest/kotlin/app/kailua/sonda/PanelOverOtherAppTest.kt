package app.kailua.sonda

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.ServerSocket
import java.util.regex.Pattern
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
        device.executeShellCommand("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS")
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
    fun elPanelSigueVivoSobreOtraAppYNoLeRobaLosToques() {
        // Con la app adelante, como la va a arrancar una persona: Android no deja iniciar
        // un servicio en primer plano desde atrás.
        app.startActivity(
            Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        waitFor("la sonda adelante", By.text("Empezar"))
        instrumentation.runOnMainSync { SondaService.start(app, "127.0.0.1", server.localPort) }

        waitFor("el panel", By.text("Minimizar"))

        // No los Ajustes de Android: esa app oculta a propósito las ventanas superpuestas.
        app.startActivity(
            Intent().setClassName(instrumentation.context.packageName, OTHER_APP).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        val chart = waitFor("la otra app adelante", By.text("Toques: 0"))
        waitFor("el panel con datos encima de la otra app", By.text("12,1 kn 45°"))

        chart.click()
        waitFor("el toque fuera del panel en la otra app", By.text("Toques: 1"))

        waitFor("el botón de minimizar", By.text("Minimizar")).click()
        waitFor("el panel minimizado", By.text("Kailua")).click()
        waitFor("el panel restaurado", By.text("12,1 kn 45°"))
        waitFor("la otra app sin los toques del panel", By.text("Toques: 1"))
    }

    private fun waitFor(what: String, selector: BySelector): UiObject2 =
        checkNotNull(device.wait(Until.findObject(selector), TIMEOUT)) { "Falta $what. En pantalla: ${onScreen()}" }

    private fun onScreen() = device.findObjects(By.text(Pattern.compile(".+"))).map { it.text }

    private companion object {
        const val TIMEOUT = 15_000L
        const val OTHER_APP = "app.kailua.sonda.OtherAppActivity"
    }
}
