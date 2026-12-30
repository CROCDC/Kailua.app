package app.kailua

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Lo que Robolectric no puede asegurar: el servicio con la app atrás, el panel sobre otra app y Descargas. */
@RunWith(AndroidJUnit4::class)
class AppOnDeviceTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val app: Context = instrumentation.targetContext
    private val logName = "nmea-prueba-${System.currentTimeMillis()}.txt"

    @Before
    fun setUp() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            instrumentation.uiAutomation.grantRuntimePermission(app.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    @After
    fun tearDown() {
        device.executeShellCommand("appops set ${app.packageName} SYSTEM_ALERT_WINDOW default")
        app.contentResolver.delete(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            "${MediaColumns.DISPLAY_NAME} = ?",
            arrayOf(logName),
        )
        File(app.filesDir, "registros/$logName").delete()
    }

    private fun launchApp() = app.startActivity(
        app.packageManager.getLaunchIntentForPackage(app.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    private fun find(text: String): UiObject2 =
        checkNotNull(device.wait(Until.findObject(By.textContains(text)), 15_000)) { "No aparece: $text" }

    private fun scrollTo(text: String): UiObject2 {
        repeat(5) {
            device.wait(Until.findObject(By.textContains(text)), 2_000)?.let { return it }
            device.findObject(By.scrollable(true))?.scroll(Direction.DOWN, 0.8f)
        }
        return find(text)
    }

    @Test
    fun elSimuladorSigueConLaAppAtras() {
        launchApp()
        find("Ajustes").click()
        scrollTo("Simulador").click()
        find("SIMULADO")
        find("Viento").click()
        find("Viento real")

        device.pressHome()
        assertTrue(device.wait(Until.gone(By.text("Registro")), 10_000))
        val service = device.executeShellCommand("dumpsys activity services ${app.packageName}")
        assertTrue(service, service.contains("isForeground=true"))

        launchApp()
        find("SIMULADO")
        find("Ajustes").click()
        scrollTo("Simulador").click()
        assertTrue("vuelve a los datos del barco", device.wait(Until.gone(By.text("SIMULADO")), 10_000))
    }

    @Test
    fun elPanelFlotaSobreOtraAppYNoLeRobaLosToques() {
        device.executeShellCommand("appops set ${app.packageName} SYSTEM_ALERT_WINDOW allow")
        launchApp()
        find("Ajustes").click()
        scrollTo("Simulador").click()
        find("SIMULADO")

        // No los Ajustes de Android: esa app oculta a propósito las ventanas superpuestas.
        app.startActivity(
            Intent().setClassName(instrumentation.context.packageName, "app.kailua.OtherAppActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        val chart = find("Toques: 0")
        find("SOG, kn")
        chart.click()
        find("Toques: 1")

        val before = minimizeButton().visibleBounds
        device.drag(before.left - 40, before.centerY(), before.left - 40, before.centerY() + 300, 30)
        assertTrue("se arrastra", minimizeButton().visibleBounds.top > before.top + 100)

        minimizeButton().click()
        find("Kailua").click()
        find("SOG, kn")
        find("Toques: 1")

        launchApp()
        assertTrue("se va al volver", device.wait(Until.gone(By.desc("Minimizar")), 10_000))
        find("Ajustes").click()
        scrollTo("Simulador").click()
        assertTrue(device.wait(Until.gone(By.text("SIMULADO")), 10_000))
    }

    private fun minimizeButton(): UiObject2 =
        checkNotNull(device.wait(Until.findObject(By.desc("Minimizar")), 15_000)) { "No aparece el panel" }

    @Test
    fun elRegistroLlegaEnteroADescargas() {
        val content = "2026-12-26 15:00:00.000 \$WIMWV,45,R,6.2,M,A*0B\n"
        File(app.filesDir, "registros").apply { mkdirs() }.resolve(logName).run {
            writeText(content)
            setLastModified(System.currentTimeMillis() + 60_000) // primero en la lista
        }
        launchApp()
        find("Registro").click()
        scrollTo("Descargar").click()
        find("Guardado en Descargas: $logName")
        assertEquals(content, readFromDownloads())
    }

    private fun readFromDownloads(): String {
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val id = app.contentResolver.query(
            collection,
            arrayOf(MediaColumns._ID),
            "${MediaColumns.DISPLAY_NAME} = ?",
            arrayOf(logName),
            null,
        )!!.use {
            assertTrue("no está en Descargas", it.moveToFirst())
            it.getLong(0)
        }
        return app.contentResolver.openInputStream(collection.buildUpon().appendPath("$id").build())!!
            .bufferedReader().use { it.readText() }
    }
}
