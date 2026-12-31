package app.kailua

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.CloseCause
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.LinkStatus
import app.kailua.core.domain.update.InstalledVersion
import app.kailua.core.testing.FakeAppLog
import app.kailua.core.testing.FakeBoatRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager.ApplicationExitInfoBuilder
import java.io.ByteArrayInputStream

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class AppDiagnosticsTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val log = FakeAppLog()
    private val boat = FakeBoatRepository()
    private val diagnostics = AppDiagnostics(app, log, log, InstalledVersion("0.6", 30, "abc1234", ""), boat)
    private val android = Thread.getDefaultUncaughtExceptionHandler()

    @After
    fun tearDown() = Thread.setDefaultUncaughtExceptionHandler(android)

    private fun logged(text: String) = assertTrue("falta «$text» en ${log.entries}", log.entries.any { text in it })

    private fun exit(reason: Int, atMs: Long, trace: String? = null) =
        shadowOf(app.getSystemService(ActivityManager::class.java)).addApplicationExitInfo(
            ApplicationExitInfoBuilder.newBuilder()
                .setProcessName(app.packageName).setPid(1).setReason(reason).setTimestamp(atMs).setPss(80 * 1024)
                .setTraceInputStream(trace?.let { ByteArrayInputStream(it.toByteArray()) })
                .build(),
        )

    @Test
    fun `al arrancar dice que version es y como termino la anterior`() {
        exit(ApplicationExitInfo.REASON_CRASH, atMs = 0) // de antes de lo último anotado
        exit(ApplicationExitInfo.REASON_ANR, atMs = 1_000, trace = "\"main\" en Panel.kt")
        exit(ApplicationExitInfo.REASON_LOW_MEMORY, atMs = 2_000)
        log.event("lo último que anotó el proceso anterior") // FakeAppLog lo fecha en 1 ms
        diagnostics.start()
        val seen = log.entries.drop(1)
        assertEquals("$seen", 4, seen.size)
        assertTrue(seen[0], "se colgó" in seen[0] && "80 MB" in seen[0])
        assertTrue(seen[1], "\"main\" en Panel.kt" in seen[1])
        assertTrue(seen[2], "por falta de memoria" in seen[2])
        assertTrue(seen[3], "Kailua 0.6, build 30 (abc1234)" in seen[3])
    }

    @Test
    fun `cada forma de terminar tiene su explicacion`() {
        listOf(
            ApplicationExitInfo.REASON_CRASH to "se cerró por un error",
            ApplicationExitInfo.REASON_CRASH_NATIVE to "error nativo",
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE to "gastar de más",
            ApplicationExitInfo.REASON_SIGNALED to "el sistema la mató",
            ApplicationExitInfo.REASON_USER_REQUESTED to "a mano",
            ApplicationExitInfo.REASON_OTHER to "motivo ${ApplicationExitInfo.REASON_OTHER} de Android",
        ).also { reasons -> reasons.forEachIndexed { i, (reason, _) -> exit(reason, atMs = 10L + i) } }
            .also { diagnostics.start() }
            .forEach { (_, text) -> logged(text) }
    }

    @Test
    @Config(sdk = [29])
    fun `en Android 10 no hay motivos, y arranca igual`() {
        diagnostics.start()
        logged("Arranca Kailua")
    }

    @Test
    fun `un error que cierra la app queda anotado, y Android la cierra igual`() {
        val closed = mutableListOf<Throwable>()
        Thread.setDefaultUncaughtExceptionHandler { _, error -> closed += error }
        diagnostics.start()
        val bug = IllegalStateException("bug")
        Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), bug)
        logged("IllegalStateException: bug")
        assertEquals(listOf<Throwable>(bug), closed)
    }

    @Test
    fun `el error se copia a Descargas, una vez por hora aunque se caiga en bucle`() {
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> }
        diagnostics.start()
        fun crash() = Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), IllegalStateException("bug"))
        log.fails = true
        crash()
        logged("No se pudo copiar el registro a Descargas")
        log.fails = false
        repeat(5) { crash() }
        assertEquals(1, log.downloaded.size)
    }

    @Test
    fun `anota cada corte una vez, aunque reintente, y si no graba`() = runTest {
        val visible = MutableStateFlow(true)
        fun show(session: BoatSession) {
            boat.session.value = session
            runCurrent()
        }
        backgroundScope.launch { diagnostics.run(visible) }
        val connected = BoatSession(link = LinkStatus.CONNECTED, recording = setOf("a"))
        show(connected)
        repeat(5) { show(connected.tick(it * 500L, 0.0)) }
        repeat(5) {
            show(BoatSession(link = LinkStatus.RETRYING, lastDrop = CloseCause.BROKEN))
            show(BoatSession(link = LinkStatus.CONNECTING, lastDrop = CloseCause.BROKEN))
        }
        show(BoatSession(link = LinkStatus.WAITING_WIFI))
        show(BoatSession(link = LinkStatus.CONNECTED))
        show(BoatSession(link = LinkStatus.CONNECTED, recordingEnded = true))
        show(BoatSession(source = DataSource.SIMULATOR))
        show(BoatSession())
        visible.value = false
        runCurrent()
        val seen = log.entries.filterNot { "Memoria" in it }
        assertTrue(seen[0], "Sin límite de batería: NO. Panel permitido: " in seen[0])
        assertEquals(
            listOf(
                "La app está a la vista",
                "Conectado al gateway, grabando",
                "Sin conexión al gateway: conexión cortada",
                "Sin WiFi",
                "Conectado al gateway, SIN GRABAR",
                "Conectado al gateway, grabación terminada a mano",
                "Datos simulados",
                "Desconectado",
                "La app queda atrás",
            ),
            seen.drop(1).distinct().filterNot { it == "Desconectado" && seen.indexOf(it) < 2 },
        )
    }

    @Test
    fun `anota la memoria cada diez minutos, y cuando Android la pide`() = runTest {
        backgroundScope.launch { diagnostics.run(MutableStateFlow(true)) }
        advanceTimeBy(3_600_000)
        runCurrent()
        assertEquals("una hora", 7, log.entries.count { it.startsWith("Memoria: la app usa") })

        diagnostics.start()
        log.entries.clear()
        app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        app.onLowMemory()
        app.onConfigurationChanged(Configuration())
        assertTrue(log.entries.isEmpty())
        app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        logged("Android pide liberar memoria")
    }
}
