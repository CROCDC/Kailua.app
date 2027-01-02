package app.kailua

import android.Manifest
import android.app.ActivityManager
import android.app.Application
import android.app.NotificationManager
import android.app.Service
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Looper
import android.os.PowerManager
import android.view.WindowManager
import android.widget.TextView
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.kailua.core.data.NetworkModule
import app.kailua.core.data.river.Internet
import app.kailua.core.data.source.BoatNetwork
import app.kailua.core.domain.BoatRepository
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.LinkStatus
import app.kailua.core.domain.RawLine
import app.kailua.core.domain.SourceEvent
import app.kailua.core.domain.logs.AppLogRepository
import app.kailua.core.domain.logs.LogRepository
import app.kailua.core.domain.river.TideStation
import app.kailua.core.domain.settings.SettingsRepository
import app.kailua.core.domain.trips.ChartWatch
import app.kailua.core.domain.trips.Engine
import app.kailua.core.domain.trips.Mainsail
import app.kailua.core.domain.trips.Rig
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.trips.rig
import app.kailua.core.domain.trips.TripAdvice
import app.kailua.core.domain.trips.TripGuide
import app.kailua.core.domain.trips.TripRepository
import app.kailua.core.domain.update.AppVisibility
import app.kailua.core.testing.FIX
import app.kailua.core.testing.FakeAppLog
import app.kailua.core.testing.FakeBoatRepository
import app.kailua.core.testing.FakeChartWatch
import app.kailua.core.testing.FakeGateway
import app.kailua.feature.navionics.NavionicsService
import app.kailua.core.testing.WIND
import app.kailua.core.testing.forgetSharedFolders
import app.kailua.core.testing.sendLines
import app.kailua.feature.river.widget.RiverWidget
import app.kailua.feature.river.widget.RiverWidgetProvider
import app.kailua.feature.river.R as RiverR
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.net.SocketFactory
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAppTask
import org.robolectric.shadows.ShadowPowerManager
import org.robolectric.shadows.ShadowSettings

/** La app entera contra un gateway falso: pantallas, servicio, conexión y registro. */
@HiltAndroidTest
@UninstallModules(NetworkModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = "w1000dp-h1600dp")
class AppIntegrationTest {

    private val hilt = HiltAndroidRule(this)
    private val compose = createEmptyComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(hilt).around(compose)

    @BindValue
    val network = BoatNetwork { flowOf(SocketFactory.getDefault()) }

    @BindValue
    val internet = Internet { throw IOException("sin internet") }

    @Inject lateinit var repository: BoatRepository
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var logs: LogRepository
    @Inject lateinit var trips: TripRepository
    @Inject lateinit var chart: ChartWatch
    @Inject lateinit var appLogs: AppLogRepository
    @Inject lateinit var visibility: AppVisibility
    @Inject lateinit var turnOff: TurnOff

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val gateway = FakeGateway()
    private var service: ServiceController<BoatService>? = null

    @Before
    fun setUp() {
        forgetSharedFolders()
        hilt.inject()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        unrestricted(true)
        runBlocking { settings.setGateway(gateway.host, gateway.port) }
    }

    @After
    fun tearDown() {
        repository.disconnect()
        gateway.close()
    }

    private fun unrestricted(on: Boolean) =
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, on)

    @Test
    fun `pide que el ahorro de bateria no corte la grabacion`() {
        unrestricted(false)
        launchApp { scenario ->
            waitFor("el pedido") {
                var action: String? = null
                scenario.onActivity { action = shadowOf(it).nextStartedActivity?.action }
                action == "android.settings.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS"
            }
        }
    }

    /** Robolectric no lanza los servicios que pide la app: esto hace de sistema. */
    private fun runRequestedService(): ServiceController<BoatService> {
        val intent = checkNotNull(shadowOf(app).nextStartedService) { "La app no pidió el servicio" }
        return Robolectric.buildService(BoatService::class.java, intent).create().startCommand(0, 1).also { service = it }
    }

    private fun waitFor(what: String, condition: () -> Boolean) = compose.waitUntil(what, 10_000) {
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }

    private fun waitForText(text: String) = waitFor("texto: $text") {
        compose.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun launchApp(test: (ActivityScenario<MainActivity>) -> Unit) =
        ActivityScenario.launch(MainActivity::class.java).use(test)

    @Test
    fun `abrir la app alcanza para ver los datos, y desconectar suelta el gateway`() = launchApp {
        val running = runRequestedService()
        val client = gateway.awaitClient()
        client.sendLines(WIND, FIX)
        waitForText("45° estribor")
        waitForText("Conectado al gateway · Grabando")
        assertNotNull(shadowOf(running.get()).lastForegroundNotification)
        assertTrue("sigue con la pantalla apagada", ShadowPowerManager.getLatestWakeLock().isHeld)
        val wifi = shadowOf(app.getSystemService(WifiManager::class.java))
        assertEquals("y con la WiFi despierta", 1, wifi.activeLockCount)
        assertEquals("si el sistema lo mata, vuelve", Service.START_STICKY, running.get().onStartCommand(null, 0, 2))

        compose.onNodeWithText("Barco").performClick()
        compose.onNodeWithText("Desconectar").performClick()
        assertNotNull(shadowOf(app).nextStoppedService)
        running.destroy()
        waitForText("Desconectado")
        assertFalse(ShadowPowerManager.getLatestWakeLock().isHeld)
        assertEquals(0, wifi.activeLockCount)
        assertEquals(-1, client.getInputStream().read())
        compose.onNodeWithText("Conectar").performClick()
        assertNotNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun `apagarla pregunta, suelta el gateway, cierra la app y no vuelve hasta abrirla`() = launchApp { scenario ->
        val running = runRequestedService()
        val client = gateway.awaitClient()
        client.sendLines(WIND, FIX)
        waitForText("Conectado al gateway · Grabando")
        runBlocking { trips.start() }
        val task = ShadowAppTask.newInstance()
        shadowOf(app.getSystemService(ActivityManager::class.java)).setAppTasks(listOf(task))
        compose.onNodeWithText("Barco").performClick()
        compose.onNodeWithText("Apagar").performClick()
        var question: Intent? = null
        scenario.onActivity { question = shadowOf(it).nextStartedActivity }
        assertEquals(TurnOffActivity::class.java.name, question!!.component!!.className)

        // Un toque sin querer no corta nada.
        ActivityScenario.launch<TurnOffActivity>(question!!).use {
            waitForText("Deja de grabar hasta que la vuelvas a abrir. Hay una salida en curso")
            compose.onNodeWithText("Dejarla encendida").performClick()
            it.onActivity { question -> assertTrue("se cierra la pregunta", question.isFinishing) }
        }
        assertNull(shadowOf(app).nextStoppedService)
        assertFalse(shadowOf(task).isFinishedAndRemoved)

        ActivityScenario.launch<TurnOffActivity>(question!!).use {
            waitForText("¿Apagar Kailua?")
            compose.onNode(hasText("Apagar") and hasAnyAncestor(isDialog())).performClick()
            it.onActivity { question -> assertTrue("se cierra la pregunta", question.isFinishing) }
        }
        assertEquals(BoatService::class.java.name, shadowOf(app).nextStoppedService.component!!.className)
        assertTrue("sale también de recientes", shadowOf(task).isFinishedAndRemoved)
        assertTrue(turnOff.isOff)
        running.destroy()
        waitFor("suelta el gateway") { repository.session.value.link == LinkStatus.DISCONNECTED }
        assertEquals(-1, client.getInputStream().read())
        assertFalse(ShadowPowerManager.getLatestWakeLock().isHeld)
        assertTrue("queda anotado", appLogs.tail().any { "Apagada a mano" in it })
        assertNull("nadie la vuelve a prender", shadowOf(app).nextStartedService)
        assertNotNull("la salida queda abierta", runBlocking { trips.current.first() })

        ActivityScenario.launch(MainActivity::class.java).use {
            assertNotNull("abrirla la prende", shadowOf(app).nextStartedService)
            assertFalse(turnOff.isOff)
        }
    }

    /** Al apagarla suelta el barco, y puede instalarse una versión nueva antes de que Android la dé por oculta. */
    @Test
    fun `recien apagada no cuenta como a la vista, y actualizarse no la abre`() {
        val process = ProcessLifecycleOwner.get().lifecycle as LifecycleRegistry // Robolectric no lo mueve solo
        process.currentState = Lifecycle.State.STARTED
        try {
            assertTrue(visibility.isVisible())
            turnOff.now()
            assertFalse(visibility.isVisible())
            turnOff.opened()
            assertTrue(visibility.isVisible())
        } finally {
            process.currentState = Lifecycle.State.CREATED
        }
        assertFalse(visibility.isVisible())
    }

    @Test
    fun `la pregunta de apagar dice que se pierde`() {
        fun text(link: LinkStatus) = turnOffText(BoatSession(link = link), sailing = false)
        assertEquals("Deja de grabar hasta que la vuelvas a abrir.", text(LinkStatus.CONNECTED))
        assertEquals("Deja de buscar el barco hasta que la vuelvas a abrir.", text(LinkStatus.WAITING_WIFI))
        assertEquals("Se cierra. Al abrirla, vuelve a conectarse sola.", text(LinkStatus.DISCONNECTED))
    }

    @Test
    fun `el registro se comparte, se borra y se reproduce como SIMULADO`() = launchApp { scenario ->
        val running = runRequestedService()
        gateway.awaitClient().sendLines(WIND, FIX)
        waitForText("12,1")
        repository.disconnect()
        running.destroy()
        waitForText("Desconectado")

        compose.onNodeWithText("Barco").performClick()
        compose.onNodeWithText("Registros").performClick()
        waitForText("Reproducir")
        // Los dos archivos de la conexión son una sola grabación: se comparte entera.
        val recorded = logs.list()
        assertEquals(2, recorded.size)
        val log = recorded.single { !it.isTrack }
        waitFor("una sola grabación") { compose.onAllNodesWithText("Compartir").fetchSemanticsNodes().size == 1 }
        compose.onNodeWithText("Compartir").performClick()
        scenario.onActivity { activity ->
            @Suppress("DEPRECATION")
            val send = shadowOf(activity).nextStartedActivity.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
            @Suppress("DEPRECATION")
            val shared = send.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)!!.map { it.lastPathSegment }
            assertEquals(recorded.map { it.name }.toSet(), shared.toSet())
        }

        File(app.filesDir, "registros/${log.name}").writeText("12:00:00 $WIND\n12:00:10 $WIND\n") // que dure lo suficiente para verlo
        compose.onNodeWithText("Reproducir").performClick()
        waitForText("SIMULADO · reproduciendo un registro")
        waitForText("Cortar la reproducción") // el cartel llega antes que la conexión
        compose.onNodeWithText("Cortar la reproducción").performClick()
        waitFor("en vivo") { repository.session.value.source == DataSource.LIVE }
        repository.disconnect()
        waitFor("desconectado") { repository.session.value.link == LinkStatus.DISCONNECTED }

        compose.onAllNodesWithText("Borrar")[0].performClick()
        compose.onNodeWithText("Borrarlo").performClick()
        waitForText("Borrado: ")

        // Lo de la app va aparte de lo que llegó de los instrumentos.
        assertTrue(logs.list().none { "app" in it.name })
        compose.onNodeWithText("App").performClick()
        waitForText("Se enciende la conexión")
        waitForText("kailua-app.txt")
        compose.onNodeWithText("Registros").performClick()
        waitForText("Importar un registro")
        compose.onNodeWithText("Equipos").performClick()
        waitForText("Anemómetro")
    }

    @Test
    fun `terminar la grabacion desde Registros empieza otra, y la terminada se borra sin dejar de grabar`() = launchApp {
        runRequestedService()
        val client = gateway.awaitClient()
        client.sendLines(WIND, FIX)
        waitForText("12,1")
        waitForText("Conectado al gateway · Grabando")
        compose.onNodeWithText("Barco").performClick()
        compose.onNodeWithText("Registros").performClick()
        // Una sola grabación, con la hora a la que empezó, y ningún botón del que haya que acordarse.
        waitForText("Grabando desde las ")
        assertEquals(1, compose.onAllNodesWithText("Grabando desde las ", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText("Borrar").fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText("Grabar").fetchSemanticsNodes().size)
        val first = repository.session.value.recording

        compose.onNodeWithText("Terminar y empezar otra").performClick()
        waitForText("Grabación terminada: ya se puede borrar. Se sigue grabando en una nueva.")
        val second = repository.session.value.recording
        assertEquals(2, second.size)
        assertTrue(second.none { it in first })
        assertEquals(LinkStatus.CONNECTED, repository.session.value.link)
        waitForText("Conectado al gateway · Grabando")
        assertEquals(0, compose.onAllNodesWithText("Sin grabar", substring = true).fetchSemanticsNodes().size)
        waitFor("comprimida") { logs.list().any { it.name.endsWith(".gz") } }
        waitFor("las dos a la vista") { compose.onAllNodesWithText("Compartir").fetchSemanticsNodes().size == 2 }

        // La terminada se borra entera; la que se graba sigue, con el mismo cliente.
        compose.onNodeWithText("Borrar").performClick()
        compose.onNodeWithText("Borrarlo").performClick()
        waitForText("Borrado: nmea-")
        assertEquals(second, logs.list().map { it.name }.toSet())
        assertEquals(second, repository.session.value.recording)
        client.sendLines(WIND)
        val nmea = second.single { it.startsWith("nmea") }
        waitFor("grabado en la nueva") { File(app.filesDir, "registros/$nmea").readText().lines().count { WIND in it } >= 1 }
    }

    @Test
    fun `importa un registro de otra app y lo descarga`() = launchApp { scenario ->
        compose.onNodeWithText("Barco").performClick()
        compose.onNodeWithText("Registros").performClick()
        waitForText("Todavía no hay registros")
        val uri = Uri.parse("content://otra/registro.log")
        shadowOf(app.contentResolver).registerInputStream(uri, ByteArrayInputStream("12:00:00 $WIND\n".toByteArray()))
        pickFile(scenario, uri)
        waitForText("Importado: importado-registro.txt")
        val broken = Uri.parse("content://otra/roto")
        shadowOf(app.contentResolver).registerInputStream(broken, object : InputStream() {
            override fun read(): Int = throw IOException("se cortó")
        })
        pickFile(scenario, broken)
        waitForText("No se pudo leer ese archivo.")
        compose.onNodeWithText("Descargar").performClick()
        waitForText("Guardado en Descargas: importado-registro.txt")
    }

    private fun pickFile(scenario: ActivityScenario<MainActivity>, uri: Uri) {
        compose.onNodeWithText("Importar un registro").performClick()
        scenario.onActivity {
            val request = shadowOf(it).nextStartedActivityForResult
            shadowOf(it).receiveResult(request.intent, android.app.Activity.RESULT_OK, Intent().setData(uri))
        }
    }

    @Test
    fun `el simulador se ve en todas las pantallas y no graba`() = launchApp {
        runRequestedService()
        compose.onNodeWithText("Ajustes").performClick()
        waitForText("Simulador")
        compose.onNodeWithText("Simulador").performScrollTo().performClick()
        listOf("Ajustes", "Río", "Salidas", "Barco", "Registros", "App", "Equipos", "Navegar").forEach {
            compose.onNodeWithText(it).performClick()
            waitForText("SIMULADO")
        }
        waitForText("Viento real")
        waitForText("est.")
        waitForText("Sin conexión al barco · Sin grabar")
        assertFalse(repository.session.value.isRecording)
    }

    @Test
    fun `la pantalla no se apaga, y el brillo solo se fuerza si se pide`() = launchApp { scenario ->
        fun window(): WindowManager.LayoutParams {
            lateinit var attributes: WindowManager.LayoutParams
            scenario.onActivity { attributes = it.window.attributes }
            return attributes
        }
        assertTrue(window().flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0)
        compose.onNodeWithText("Ajustes").performClick()
        waitForText("Brillo al máximo de día")
        assertEquals(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE, window().screenBrightness)
        compose.onNodeWithText("Brillo al máximo de día").performScrollTo().performClick()
        waitFor("brillo al máximo") { window().screenBrightness == WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL }
        compose.onNodeWithText("Tema nocturno").performScrollTo().performClick()
        waitFor("de noche no") { window().screenBrightness == WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
    }

    private fun night() = runBlocking { settings.settings.first() }.night

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land")
    fun `acostada, las secciones van al costado y de ahi mismo se pasa a noche`() = launchApp {
        compose.onNodeWithText("Noche").performClick()
        waitFor("de noche") { night() }
        compose.onNodeWithText("Día").performClick()
        waitFor("de día") { !night() }
        listOf("Río" to "Sin internet: es lo último que se bajó.", "Salidas" to "Empezar salida", "Barco" to "Anemómetro", "Ajustes" to "Simulador", "Navegar" to "Viento aparente").forEach { (section, shown) ->
            compose.onNodeWithText(section).performClick()
            waitForText(shown)
            compose.onNodeWithText(section).assertIsSelected()
        }
        compose.onAllNodesWithContentDescription("Tema de noche").assertCountEquals(0) // uno solo, y está en la barra
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun `en un telefono acostado entra todo, y el cambio a noche queda arriba`() = launchApp {
        runRequestedService()
        gateway.awaitClient().sendLines(WIND, FIX)
        waitForText("45° estribor")
        waitForText("Viento real")
        waitForText("Empezar salida")
        compose.onAllNodesWithText("Noche").assertCountEquals(0)
        compose.onNodeWithContentDescription("Tema de noche").performClick()
        waitFor("de noche") { night() }
        compose.onNodeWithContentDescription("Tema de día").performClick()
        waitFor("de día") { !night() }
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun `lo que anda mal se ve desde cualquier pantalla, y tocarlo lleva a donde se arregla`() = launchApp {
        compose.onNodeWithText("Ajustes").performClick()
        waitForText("Desconectado · Sin grabar")
        compose.onNodeWithText("Desconectado · Sin grabar").performClick()
        waitForText("Conectar")
        compose.onNodeWithText("Barco").assertIsSelected()
        runBlocking { this@AppIntegrationTest.settings.setGateway("192.0.2.1", 1) }
        compose.onNodeWithContentDescription("Tema de noche").performClick()
        waitFor("de noche") { night() }
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun `en el telefono las velas se cambian desde los instrumentos, en una hoja`() = launchApp {
        val running = runRequestedService()
        gateway.awaitClient().sendLines(WIND, FIX)
        waitForText("Empezar salida")
        compose.onNodeWithText("Empezar salida").performClick()
        waitForText("A motor")
        compose.onNodeWithText("A vela").performClick()
        compose.onNodeWithContentDescription("Cambiar las velas").performClick()
        waitForText("2 rizos")
        compose.onNodeWithText("2 rizos").performClick()
        waitFor("la mayor") { runBlocking { trips.current.first() }?.rig?.sails?.mainsail == Mainsail.REEF_2 }
        compose.onNodeWithText("Génova 2").performClick()
        waitFor("las velas") { runBlocking { trips.current.first() }?.rig?.sails == Sails(Mainsail.REEF_2, "Génova 2") }
        compose.onNodeWithContentDescription("Génova 2 al 50 %").performScrollTo().performClick()
        waitFor("cuánto va") { runBlocking { trips.current.first() }?.rig?.sails == Sails(Mainsail.REEF_2, "Génova 2", 50) }
        assertTrue(runBlocking { trips.current.first() }!!.rig.isSailing)
        compose.onNodeWithText("Terminar salida").performClick()
        waitFor("terminada") { runBlocking { trips.current.first() } == null }
        waitForText("Empezar salida")
        compose.onAllNodesWithText("2 rizos").assertCountEquals(0)
        running.destroy()
        runBlocking { trips.finished.first().forEach { trips.delete(it.trip.id) } }
    }

    @Test
    fun `los ajustes se guardan de verdad`() = launchApp {
        compose.onNodeWithText("Ajustes").performClick()
        waitForText("Tema nocturno")
        compose.onNodeWithText("Tema nocturno").performClick()
        compose.onNodeWithText("Alineación del anemómetro").performScrollTo().performClick()
        compose.onNodeWithText("1° a estribor").performScrollTo().performClick()
        waitForText("1° estribor")
        assertEquals(1.0, runBlocking { settings.settings.first() }.alignmentDeg, 0.0)
        assertTrue(runBlocking { settings.settings.first() }.night)
        compose.onNode(hasText("Gateway") and hasClickAction()).performScrollTo().performClick()
        assertTrue(compose.onAllNodes(hasSetTextAction() and hasText(gateway.host)).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun `al salir de la app aparece el panel, con lo que publican los modulos`() {
        ShadowSettings.setCanDrawOverlays(true)
        launchApp { scenario ->
            val running = runRequestedService()
            gateway.awaitClient().sendLines(WIND, FIX)
            waitForText("45° estribor")
            compose.onNodeWithText("Ajustes").performClick()
            // En la tablet, la página del panel flotante ya está a la vista.
            waitForText("Viento real estimado")
            compose.onNodeWithText("VMG").performScrollTo().performClick()
            scenario.moveToState(Lifecycle.State.CREATED)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1)) // lo que tarda Android en darla por oculta
            waitFor("el panel") {
                compose.onAllNodesWithContentDescription("Minimizar").fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            }
            waitFor("el VMG en el panel, y no solo en los ajustes") {
                val inPanel = hasText("VMG") and hasAnyAncestor(hasAnyDescendant(hasContentDescription("Minimizar")))
                compose.onAllNodes(inPanel, useUnmergedTree = true).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            }
            running.destroy()
            waitFor("sin panel") {
                compose.onAllNodesWithContentDescription("Minimizar").fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty()
            }
        }
    }

    @Test
    fun `una salida se empieza, se marca, sobrevive al servicio y se termina`() = launchApp {
        val running = runRequestedService()
        val client = gateway.awaitClient()
        client.sendLines(WIND, FIX)
        compose.onNodeWithText("Salidas").performClick()
        waitForText("Empezar salida")
        compose.onNodeWithText("Empezar salida").performClick()
        waitForText("Terminar salida")
        // Lo que se toca navegando está al pie de los instrumentos.
        compose.onNodeWithText("Navegar").performClick()
        waitForText("En salida")
        compose.onNodeWithText("A vela").performClick()
        compose.onNodeWithText("Génova 1").performClick()
        waitFor("una muestra") {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            client.sendLines(WIND, FIX)
            runBlocking { trips.current.first() }?.last?.awsKnots != null
        }
        running.destroy()
        assertTrue(runBlocking { trips.current.first() }!!.rig.isSailing)
        compose.onNodeWithText("Terminar").performClick()
        waitForText("Seguir la que terminó recién")
        assertEquals(1, runBlocking { trips.finished.first() }.size)

        compose.onNodeWithText("Salidas").performClick()
        compose.onNodeWithContentDescription("Ver").performClick()
        waitForText("Lo que pasó")

        // De vuelta en la amarra: salió con el fuera de borda, y a media máquina.
        compose.onNodeWithText("Génova 1").performScrollTo().performClick()
        waitForText("Cómo saliste")
        compose.onNodeWithText("Fuera de borda").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Potencia al 50 %").performScrollTo().performClick()
        compose.onNodeWithText("Guardar").performClick()
        waitForText("Génova 1 + fuera de borda al 50")
        val corrected = runBlocking { trips.load(trips.finished.first().single().trip.id) }!!
        assertEquals(Rig(Sails(headsail = "Génova 1"), Engine.OUTBOARD, 50), corrected.events.rig)
        assertEquals(0L, runBlocking { trips.finished.first() }.single().sailingMs)

        // Lo que se lleva es lo corregido, en un archivo entero.
        compose.onAllNodesWithText("PDF")[1].performScrollTo().performClick() // el del detalle, al lado de la lista
        waitForText("Guardado en Descargas: salida-")
        val pdf = File(app.cacheDir, "salidas").listFiles()!!.single().also { assertEquals("pdf", it.extension) }.readText(Charsets.ISO_8859_1)
        assertTrue(pdf.startsWith("%PDF-") && pdf.endsWith("%%EOF\n"))
        listOf("fuera de borda 50 %", "G\\351nova 1").forEach { assertTrue("falta $it", "($it)" in pdf) }
        compose.onNodeWithText("Para una IA").performScrollTo().performClick()
        waitForText(".txt")
        val text = File(app.cacheDir, "salidas").listFiles()!!.single { it.extension == "txt" }.readText()
        assertTrue(text, ",Génova 1,fuera de borda,50," in text)

        compose.onNodeWithText("Deshacer lo último").performScrollTo().performClick()
        waitFor("lo de antes") { runBlocking { trips.load(corrected.trip.id) }!!.events.rig.isSailing }

        waitForText("Borrar")
        compose.onNodeWithText("Borrar").performClick()
        compose.onNodeWithText("Borrarla").performClick()
        waitForText("Acá quedan tus salidas")
        assertEquals(0, runBlocking { trips.finished.first() }.size)
    }

    @Test
    fun `con la app atras, la salida que empezo sola y la sugerencia son un aviso que se contesta con un toque`() {
        val prompts = MutableStateFlow(false)
        val boat = FakeBoatRepository()
        val guide = TripGuide(boat, trips, FakeChartWatch(), FakeAppLog())
        val scope = MainScope()
        scope.launch { guide.run() }
        scope.launch { TripPrompts(app, guide).run(prompts) }
        val shown = shadowOf(app.getSystemService(NotificationManager::class.java))
        var second = 0
        waitFor("el aviso") {
            // La base de datos contesta desde otro hilo: se navega hasta que la guía haya visto el minuto.
            val nowMs = second++ * 1000L
            boat.session.value = BoatSession(source = DataSource.LIVE).on(SourceEvent.Line(FIX), nowMs, RawLine(Instant.EPOCH, FIX))
            shadowOf(Looper.getMainLooper()).idle()
            shown.size() == 1
        }
        assertTrue("recién al minuto", second > 60)
        val notification = shown.allNotifications.single()
        assertEquals(listOf("Bien", "Descartarla"), notification.actions.map { it.title.toString() })
        assertNotNull("la salida ya empezó", runBlocking { trips.current.first() })
        app.sendBroadcast(Intent(app, TripAnswerReceiver::class.java).putExtra(TripAnswerReceiver.ADVICE, "START")) // de una versión anterior
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("lo que ya no se pregunta no hace nada", 1, shown.size())
        prompts.value = true
        waitFor("a la vista no hace falta") { shown.size() == 0 }
        prompts.value = false
        waitFor("otra vez") { shown.size() == 1 }
        notification.actions.forEach { it.actionIntent.send() }
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull("la guía de la app no estaba preguntando: no la borra", runBlocking { trips.current.first() })
        runBlocking { guide.accept(TripAdvice.STARTED) }
        waitFor("se fue el aviso") { shown.size() == 0 }

        runBlocking { trips.setEngine(null) }
        waitFor("sin velas ni motor, y andando") {
            val nowMs = second++ * 1000L
            boat.session.value = BoatSession().on(SourceEvent.Line(FIX), nowMs, RawLine(Instant.EPOCH, FIX))
            shadowOf(Looper.getMainLooper()).idle()
            shown.allNotifications.singleOrNull()?.actions?.size == 3
        }
        val which = shown.allNotifications.single()
        assertEquals(listOf("El interno", "Fuera de borda", "No"), which.actions.map { it.title.toString() })
        which.actions[1].actionIntent.send()
        waitFor("quedó el fuera de borda") { runBlocking { trips.current.first() }?.rig?.engine == Engine.OUTBOARD }
        scope.cancel()
        waitFor("sin aviso") { shown.size() == 0 }
        runBlocking { trips.finish() }
    }

    @Test
    fun `lo que se ve en Navionics llega a la guia de las salidas`() {
        val controller = Robolectric.buildService(NavionicsService::class.java).create()
        controller.get().watch.saw(true)
        assertNotNull(chart.lastNavigatingMs.value)
        controller.get().onUnbind(Intent())
        assertNull(chart.lastNavigatingMs.value)
        controller.destroy()
    }

    @Test
    fun `despues de actualizarse vuelve como estaba`() {
        val notifications = shadowOf(app.getSystemService(NotificationManager::class.java))
        val marker = File(app.noBackupFilesDir, "retomar-conexion")
        fun updated() {
            app.sendBroadcast(Intent(Intent.ACTION_MY_PACKAGE_REPLACED).setPackage(app.packageName))
            shadowOf(Looper.getMainLooper()).idle()
        }
        updated()
        assertNull("estaba desconectada", shadowOf(app).nextStartedService)
        marker.writeText("conectada")
        updated()
        assertNotNull(shadowOf(app).nextStartedService)
        assertNull("no estaba a la vista", shadowOf(app).nextStartedActivity)
        updated()
        assertNull("una sola vez", shadowOf(app).nextStartedService)

        marker.writeText("a la vista")
        updated()
        assertNull(shadowOf(app).nextStartedService)
        assertNull("sin el permiso del panel Android no la deja abrirse", shadowOf(app).nextStartedActivity)
        assertEquals(1, notifications.size())
        ShadowSettings.setCanDrawOverlays(true)
        marker.writeText("a la vista")
        updated()
        val back = shadowOf(app).nextStartedActivity
        assertEquals(MainActivity::class.java.name, back.component!!.className)
        ActivityScenario.launch<MainActivity>(back).use {
            assertNull("estaba desconectada: sigue desconectada", shadowOf(app).nextStartedService)
        }
    }

    @Test
    fun `el widget del rio muestra el lugar elegido, y tocarlo abre la app en Rio`() {
        val launcher = shadowOf(AppWidgetManager.getInstance(app))
        val provider = ComponentName(app, RiverWidgetProvider::class.java)
        runBlocking { settings.setTideStation(TideStation.COLONIA) }
        launcher.bindAppWidgetId(5, provider)
        app.sendBroadcast(Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setComponent(provider).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(5)))
        fun said(id: Int) = launcher.getViewFor(5)?.findViewById<TextView>(id)?.text?.toString()
        waitFor("el widget dibujado") { said(RiverR.id.river_widget_place) == "Colonia" }
        assertEquals("sin internet no hay viento medido, y lo dice", "sin medición", said(RiverR.id.river_widget_wind_from))
        assertEquals("ni mediciones del agua", "Sin mediciones: es solo la luna", said(RiverR.id.river_widget_notice))

        launcher.getViewFor(5).performClick()
        val opened = shadowOf(app).nextStartedActivity
        assertEquals(MainActivity::class.java.name, opened.component!!.className)
        ActivityScenario.launch<MainActivity>(opened).use { scenario ->
            waitForText("Sin internet: es lo último que se bajó.")
            compose.onNodeWithText("Río").assertIsSelected()
            assertNotNull("abrirla así también conecta", shadowOf(app).nextStartedService)

            // De ahí se va adonde se toque, y girar la pantalla no vuelve a Río.
            compose.onNodeWithText("Barco").performClick()
            waitForText("Anemómetro")
            scenario.recreate()
            waitForText("Anemómetro")
            compose.onNodeWithText("Barco").assertIsSelected()

            // Ya abierta, tocar el widget otra vez lleva a Río: a lo de ahora, aunque hayan quedado los pronósticos.
            compose.onNodeWithText("Río").performClick()
            compose.onNodeWithText("Pronósticos").performClick()
            waitForText("Guardar la clave")
            scenario.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, opened) }
            waitForText("Sin internet: es lo último que se bajó.")
            compose.onNodeWithText("Río").assertIsSelected()
        }
    }

    @Test
    fun `el widget lleva a Rio aunque Android haya cerrado la app en otra seccion`() {
        val saved = Bundle()
        val before = Robolectric.buildActivity(MainActivity::class.java).setup()
        compose.onNodeWithText("Barco").performClick()
        waitForText("Anemómetro")
        before.pause().stop().saveInstanceState(saved).destroy()

        // Android la rearma con lo que guardó, y recién después le entrega el toque del widget.
        val fromWidget = Intent(app, MainActivity::class.java).putExtra(RiverWidget.OPEN_RIVER, true)
        val after = Robolectric.buildActivity(MainActivity::class.java).create(saved).start().restoreInstanceState(saved).postCreate(saved)
        after.newIntent(fromWidget).resume().visible()
        waitForText("Sin internet: es lo último que se bajó.")
        compose.onNodeWithText("Río").assertIsSelected()
        after.pause().stop().destroy()
    }

    @Test
    fun `al volver desde la lista de recientes no se repite el pedido del widget`() {
        // Si la abrió el widget, Android guarda ese aviso y lo repite cada vez que la reabre desde ahí.
        val replayed = Intent(app, MainActivity::class.java).putExtra(RiverWidget.OPEN_RIVER, true).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        val reopened = Robolectric.buildActivity(MainActivity::class.java, replayed).setup()
        waitForText("Viento aparente")
        compose.onNodeWithText("Navegar").assertIsSelected()
        reopened.pause().stop().destroy()
    }

    @Test
    fun `si Android no lo deja arrancar atras, se apaga sin romperse`() {
        val controller = Robolectric.buildService(BoatService::class.java, null).create()
        shadowOf(controller.get()).setThrowInStartForeground(IllegalStateException("app atrás"))
        assertEquals(Service.START_NOT_STICKY, controller.get().onStartCommand(null, 0, 1))
        assertTrue(shadowOf(controller.get()).isStoppedBySelf)
        assertEquals(LinkStatus.DISCONNECTED, repository.session.value.link)
        assertTrue("queda anotado", appLogs.tail().any { "Android no dejó seguir" in it })
        controller.destroy()
    }
}
