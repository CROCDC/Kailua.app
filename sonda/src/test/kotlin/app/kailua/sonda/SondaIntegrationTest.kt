package app.kailua.sonda

import android.Manifest
import android.app.Application
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.os.Looper
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.kailua.sonda.link.wifiSockets
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowWindowManagerImpl
import java.io.File
import javax.net.SocketFactory

/** La app entera contra un gateway falso: pantalla, servicio, conexión y panel. */
@RunWith(RobolectricTestRunner::class)
class SondaIntegrationTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>() as SondaApp
    private val gateway = FakeGateway()

    @Before
    fun setUp() {
        app.sockets = { flowOf(SocketFactory.getDefault()) }
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ShadowSettings.setCanDrawOverlays(true)
    }

    @After
    fun tearDown() {
        app.session.stop()
        gateway.close()
    }

    private fun waitForText(text: String) = compose.waitUntil(10_000) {
        shadowOf(Looper.getMainLooper()).idle()
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    /** El botón de la pantalla: el panel es otra ventana y repite alguno. */
    private fun onScreen(text: String) = compose.onNode(hasText(text) and hasAnyAncestor(hasScrollAction()))

    private fun launch(test: (ActivityScenario<MainActivity>) -> Unit) =
        ActivityScenario.launch(MainActivity::class.java).use(test)

    private fun startFromScreen() {
        compose.onNodeWithText("192.168.4.1").performTextReplacement(gateway.host)
        compose.onNodeWithText("10110").performTextReplacement(gateway.port.toString())
        compose.onNodeWithText("Empezar").performClick()
    }

    @Test
    fun `de empezar a compartir`() = launch { scenario ->
        startFromScreen()
        val intent = shadowOf(app).nextStartedService
        val service = Robolectric.buildService(SondaService::class.java, intent).create().startCommand(0, 1)

        gateway.awaitClient().sendLines(WIND, FIX)
        waitForText("2 frases")
        assertNotNull(shadowOf(service.get()).lastForegroundNotification)

        onScreen("Nueva fase").performScrollTo().performClick()
        waitForText("Fase 2")

        onScreen("Terminar").performScrollTo().performClick()
        assertNotNull(shadowOf(app).nextStoppedService)
        service.destroy()
        waitForText("Detenida")

        onScreen("Compartir").performScrollTo().performClick()
        lateinit var chooser: Intent
        scenario.onActivity { chooser = shadowOf(it).nextStartedActivity }
        @Suppress("DEPRECATION")
        val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        @Suppress("DEPRECATION")
        assertEquals(2, send.getParcelableArrayListExtra<android.net.Uri>(Intent.EXTRA_STREAM)!!.size)
        assertTrue(File(app.filesDir, "sonda/informe.txt").readText().contains("FASE 2"))
        assertTrue(app.session.rawFile!!.readText().contains(WIND))
    }

    @Test
    fun `sin permiso lleva a los ajustes y no muestra el panel`() {
        ShadowSettings.setCanDrawOverlays(false)
        launch { scenario ->
            compose.onNodeWithText("Dar el permiso").performClick()
            scenario.onActivity {
                assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, shadowOf(it).nextStartedActivity.action)
            }
        }
        startService()
        assertNull(panelRoot())
    }

    @Test
    fun `un puerto imposible no deja empezar`() = launch {
        compose.onNodeWithText("10110").performTextReplacement("99999")
        compose.onNodeWithText("Empezar").assertIsNotEnabled()
    }

    @Test
    fun `si el sistema recrea el servicio sin datos, se apaga`() {
        val service = Robolectric.buildService(SondaService::class.java, null).create().startCommand(0, 1)
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
    }

    @Test
    fun `el panel no toma el foco, se arrastra sin salirse y se va con el servicio`() {
        val service = startService()
        val root = panelRoot()!!
        val params = root.layoutParams as WindowManager.LayoutParams
        assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, params.type)
        assertTrue(params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)

        val (x, y) = params.x to params.y
        root.drag(dx = 100f, dy = 60f)
        assertEquals(x + 100, params.x)
        assertEquals(y + 60, params.y)

        root.drag(dx = -5_000f, dy = -5_000f)
        assertEquals(0, params.x)
        assertEquals(0, params.y)

        service.destroy()
        assertNull(panelRoot())
    }

    @Test
    fun `los sockets siguen a la wifi`() = runBlocking {
        val manager = shadowOf(app.getSystemService(ConnectivityManager::class.java))
        val network = ShadowNetwork.newInstance(7)
        val other = ShadowNetwork.newInstance(8)
        val seen = mutableListOf<SocketFactory?>()
        val job = launch { wifiSockets(app).take(3).toList(seen) }
        while (manager.networkCallbacks.isEmpty()) kotlinx.coroutines.yield()
        manager.networkCallbacks.single().run {
            onAvailable(network)
            onLost(other) // otra red: no es la nuestra
            onLost(network)
        }
        job.join()
        assertEquals(listOf(false, true, false), seen.map { it != null })
        assertTrue("queda desregistrado", manager.networkCallbacks.isEmpty())
    }

    @Test
    fun `por defecto usa la wifi`() = runBlocking {
        val fresh = SondaApp::class.java.getDeclaredConstructor().newInstance()
        assertNotNull(fresh.sockets)
        assertNull(wifiSockets(app).first())
    }

    private fun startService() = Robolectric.buildService(
        SondaService::class.java,
        Intent(app, SondaService::class.java).putExtra("host", gateway.host).putExtra("port", gateway.port),
    ).create().startCommand(0, 1)

    private fun panelRoot(): View? = Shadow
        .extract<ShadowWindowManagerImpl>(app.getSystemService(WindowManager::class.java))
        .views.firstOrNull { it is app.kailua.sonda.panel.DragFrame }

    private fun View.drag(dx: Float, dy: Float) {
        fun send(action: Int, x: Float, y: Float) {
            val event = MotionEvent.obtain(0, 0, action, x, y, 0)
            (this as ViewGroup).dispatchTouchEvent(event)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, 10f, 10f)
        send(MotionEvent.ACTION_MOVE, 40f, 40f) // pasa el umbral: desde acá se mide
        send(MotionEvent.ACTION_MOVE, 40f + dx, 40f + dy)
        send(MotionEvent.ACTION_UP, 40f + dx, 40f + dy)
    }
}
