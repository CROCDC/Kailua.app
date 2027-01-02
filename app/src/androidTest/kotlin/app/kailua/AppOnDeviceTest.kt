package app.kailua

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.regex.Pattern

/** Lo que Robolectric no puede asegurar: el servicio con la app atrás, el panel sobre otra app y Descargas. */
@RunWith(AndroidJUnit4::class)
class AppOnDeviceTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val app: Context = instrumentation.targetContext
    private val logName = "nmea-prueba-${System.currentTimeMillis()}.txt"

    @Before
    fun setUp() {
        device.executeShellCommand("dumpsys deviceidle whitelist +${app.packageName}") // aceptar el pedido de batería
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

    /** Como si se tocara el ícono: Android no deja que una app atrás se abra sola. */
    private fun launchApp() {
        device.executeShellCommand("am start -W -n ${app.packageName}/.MainActivity")
    }

    private fun find(text: String): UiObject2 =
        checkNotNull(device.wait(Until.findObject(By.textContains(text)), 15_000)) { "No aparece: $text. Se ve: ${visibleTexts()}" }

    private fun visibleTexts() = device.findObjects(By.text(Pattern.compile(".+"))).mapNotNull {
        try { it.text } catch (_: StaleObjectException) { null }
    }

    private fun scrollTo(text: String, selector: BySelector = By.textContains(text)): UiObject2 {
        repeat(5) {
            device.wait(Until.findObject(selector), 2_000)?.let { return it }
            device.findObject(By.scrollable(true))?.scroll(Direction.DOWN, 0.8f)
        }
        return find(text)
    }

    /** Mira cómo está antes de tocar: un test que falló puede haberlo dejado prendido. */
    private fun setSimulator(on: Boolean) {
        find("Ajustes").click()
        val row = scrollTo("Simulador")
        if (device.hasObject(SIMULATED) != on) row.click()
        val done = if (on) Until.hasObject(SIMULATED) else Until.gone(SIMULATED)
        assertTrue("simulador: $on", device.wait(done, 15_000))
    }

    @Test
    fun elSimuladorSigueConLaAppAtras() {
        launchApp()
        setSimulator(true)
        find("Navegar").click()
        find("Viento aparente")

        device.pressHome()
        assertTrue(device.wait(Until.gone(By.text("Navegar")), 10_000))
        val service = device.executeShellCommand("dumpsys activity services ${app.packageName}")
        assertTrue(service, service.contains("isForeground=true"))

        launchApp()
        find("SIMULADO")
        setSimulator(false)
    }

    private fun runsInBackground() = "isForeground=true" in device.executeShellCommand("dumpsys activity services ${app.packageName}")

    @Test
    fun seApagaDesdeElAvisoYNoVuelveSola() {
        launchApp()
        setSimulator(true)
        device.pressHome()
        assertTrue(device.wait(Until.gone(By.text("Navegar")), 10_000))
        assertTrue(runsInBackground())
        try {
            device.openNotification()
            find("SIMULADO · ")
            val off = By.text(Pattern.compile("apagar", Pattern.CASE_INSENSITIVE)) // hay Android que pone los botones en mayúsculas
            if (!device.wait(Until.hasObject(off), 3_000)) device.findObject(By.desc(Pattern.compile("Expand.*")))?.click()
            checkNotNull(device.wait(Until.findObject(off), 10_000)) { "El aviso no ofrece apagarla. Se ve: ${visibleTexts()}" }.click()
            find("¿Apagar Kailua?")
            find("Deja de")
            checkNotNull(device.findObject(By.pkg(app.packageName).text("Apagar"))) { "Se ve: ${visibleTexts()}" }.click()
            assertTrue("se va la pregunta", device.wait(Until.gone(By.pkg(app.packageName)), 10_000))
            Thread.sleep(10_000)
            assertFalse("sigue apagada", runsInBackground())
            assertFalse("no queda en recientes", "${app.packageName}/.MainActivity" in device.executeShellCommand("dumpsys activity recents"))
        } finally {
            launchApp()
            setSimulator(false)
        }
        assertTrue("abrirla la vuelve a prender", runsInBackground())
    }

    @Test
    fun losDatosSeVenConLaPantallaBloqueada() {
        val keyguard = app.getSystemService(KeyguardManager::class.java)
        device.executeShellCommand("locksettings set-disabled false")
        launchApp()
        setSimulator(true)
        try {
            device.sleep()
            Thread.sleep(6_000) // Android bloquea un rato después de apagar
            device.wakeUp()
            assertTrue("está bloqueada", keyguard.isKeyguardLocked)
            val notice = By.pkg("com.android.systemui").textContains("SIMULADO · ")
            val title = checkNotNull(device.wait(Until.findObject(notice), 10_000)) { "No se ve bloqueada" }.text
            assertTrue(title, " kn" in title)
            assertTrue("se actualiza", device.wait(Until.gone(By.pkg("com.android.systemui").text(title)), 30_000))
        } finally {
            device.executeShellCommand("wm dismiss-keyguard")
        }
        launchApp()
        setSimulator(false)
    }

    @Test
    fun elPanelFlotaSobreOtraAppYNoLeRobaLosToques() {
        device.executeShellCommand("appops set ${app.packageName} SYSTEM_ALERT_WINDOW allow")
        launchApp()
        setSimulator(true)

        chartApp()
        find("Viento aparente")
        // Se busca con el panel ya puesto: al aparecer, lo que se había encontrado antes deja de valer.
        find("Toques: 0").visibleBounds.run { device.click(centerX(), bottom - 20) } // en una pantalla chica el panel tapa el centro
        find("Toques: 1")

        val before = minimizeButton().visibleBounds
        device.drag(before.left - 40, before.centerY(), before.left - 40, before.centerY() + 300, 30)
        assertTrue("se arrastra", minimizeButton().visibleBounds.top > before.top + 100)

        minimizeButton().click()
        find("Kailua").click()
        find("Viento aparente")
        find("Toques: 1")

        checkNotNull(device.findObject(By.desc("Cerrar"))) { "Falta la cruz" }.click()
        assertTrue("la cruz lo cierra", device.wait(Until.gone(By.desc("Minimizar")), 10_000))
        find("Toques: 1") // y no abre Kailua
        launchApp()
        find("Navegar")
        chartApp()
        minimizeButton()

        launchApp()
        assertTrue("se va al volver", device.wait(Until.gone(By.desc("Minimizar")), 10_000))
        setSimulator(false)
    }

    /** No los Ajustes de Android: esa app oculta a propósito las ventanas superpuestas. */
    private fun chartApp() = app.startActivity(
        Intent().setClassName(instrumentation.context.packageName, "app.kailua.OtherAppActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    private fun minimizeButton(): UiObject2 =
        checkNotNull(device.wait(Until.findObject(By.desc("Minimizar")), 15_000)) { "No aparece el panel" }

    @Test
    fun unaSalidaSeMiraSeExportaYSeBorra() {
        launchApp()
        setSimulator(true)
        find("Salidas").click()
        find("Empezar salida").click()
        find("Duración")
        Thread.sleep(5_000)
        scrollTo("Terminar salida").click() // en una pantalla chica queda más abajo
        find("Empezar salida")
        scrollTo("SIMULADA").click() // toda la tarjeta abre la salida
        find("no cuenta para tu barco") // el detalle; lo demás queda más abajo
        exportTrip("PDF")
        val pdf = scrollTo("Guardado en Descargas").text.substringAfter(": ")
        assertTrue(pdf, pdf.endsWith("-SIMULADO.pdf"))
        assertIsDrawn(pdf)
        exportTrip("Para una IA")
        val txt = pdf.removeSuffix("pdf") + "txt"
        val text = readFromDownloads(txt)
        assertTrue(text, "es SIMULADA" in text && "## Registro, cada 10 s" in text)
        for (file in listOf(pdf, txt)) {
            app.contentResolver.delete(MediaStore.Downloads.EXTERNAL_CONTENT_URI, "${MediaColumns.DISPLAY_NAME} = ?", arrayOf(file))
        }
        scrollTo("Borrar la salida").click()
        find("Borrarla").click()
        find("Empezar salida")
        assertTrue("se fue de la lista", device.wait(Until.gone(By.textContains("SIMULADA")), 10_000))
        setSimulator(false)
    }

    /** Cuando ofrece compartirlo ya está en Descargas. */
    private fun exportTrip(button: String) {
        scrollTo(button, By.text(button)).click() // entero: la explicación de abajo también dice PDF
        checkNotNull(device.wait(Until.findObject(By.pkg(Pattern.compile("android|.*intentresolver"))), 15_000)) { "No ofrece compartir" }
        device.pressBack()
    }

    /** El lector de PDF del equipo lo abre, y no está en blanco. */
    private fun assertIsDrawn(name: String) {
        PdfRenderer(app.contentResolver.openFileDescriptor(downloadUri(name), "r")!!).use { pdf ->
            assertTrue("${pdf.pageCount} hojas", pdf.pageCount >= 2)
            pdf.openPage(0).use { page ->
                val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                val pixels = IntArray(page.width * page.height).also { bitmap.getPixels(it, 0, page.width, 0, 0, page.width, page.height) }
                assertTrue("las letras", pixels.count { Color.luminance(it) < 0.2f } > 1_000)
                assertTrue("el fondo de la traza", bitmap.getPixel(60, 300) != Color.WHITE)
            }
        }
    }

    @Test
    fun elRegistroLlegaEnteroADescargas() {
        val content = "2026-12-26 15:00:00.000 \$WIMWV,45,R,6.2,M,A*0B\n"
        File(app.filesDir, "registros").apply { mkdirs() }.resolve(logName).run {
            writeText(content)
            setLastModified(System.currentTimeMillis() + 60_000) // primero en la lista
        }
        launchApp()
        find("Barco").click()
        find("Registros").click()
        scrollTo("Descargar").click()
        find("Guardado en Descargas: $logName")
        assertEquals(content, readFromDownloads())
    }

    private fun readFromDownloads(name: String = logName): String =
        app.contentResolver.openInputStream(downloadUri(name))!!.bufferedReader().use { it.readText() }

    private fun downloadUri(name: String): Uri {
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val id = app.contentResolver.query(
            collection,
            arrayOf(MediaColumns._ID),
            "${MediaColumns.DISPLAY_NAME} = ?",
            arrayOf(name),
            null,
        )!!.use {
            assertTrue("no está en Descargas", it.moveToFirst())
            it.getLong(0)
        }
        return collection.buildUpon().appendPath("$id").build()
    }

    private companion object {
        val SIMULATED: BySelector = By.textContains("SIMULADO")
    }
}
