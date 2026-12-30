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
import app.kailua.core.data.DataModule
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Lo que Robolectric no puede asegurar: el servicio con la app atrás y la carpeta Descargas. */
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
        app.contentResolver.delete(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            "${MediaColumns.DISPLAY_NAME} = ?",
            arrayOf(logName),
        )
        File(app.filesDir, "${DataModule.LOGS_DIR}/$logName").delete()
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
        find("Estado").click()
        scrollTo("Velocidad (est.)")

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
    fun elRegistroLlegaEnteroADescargas() {
        val content = "2026-12-26 15:00:00.000 \$WIMWV,45,R,6.2,M,A*0B\n"
        File(app.filesDir, DataModule.LOGS_DIR).apply { mkdirs() }.resolve(logName).run {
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
