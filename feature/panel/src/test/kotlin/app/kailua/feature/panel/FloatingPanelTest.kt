package app.kailua.feature.panel

import android.app.Application
import android.content.res.Configuration
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import app.kailua.core.domain.panel.PanelPlace
import app.kailua.core.domain.panel.PanelRepository
import app.kailua.core.testing.FakeAppLog
import app.kailua.core.testing.FakeBoatRepository
import app.kailua.core.testing.FakePanelRepository
import app.kailua.core.testing.FakeSettingsRepository
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowWindowManagerImpl

/** La ventana de verdad: cuándo aparece, cómo se mueve y qué recuerda. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w800dp-h1200dp-mdpi")
class FloatingPanelTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val app: Application = RuntimeEnvironment.getApplication()
    private val settings = FakeSettingsRepository()
    private val repository = FakePanelRepository()
    private val log = FakeAppLog()
    private val appVisible = MutableStateFlow(false)
    private val scope = MainScope()

    private val windows: List<View>
        get() {
            shadowOf(Looper.getMainLooper()).idle()
            val manager = app.getSystemService(WindowManager::class.java)
            return Shadow.extract<ShadowWindowManagerImpl>(manager).views
        }
    private val window get() = windows.single()
    private val params get() = window.layoutParams as WindowManager.LayoutParams

    @Before
    fun setUp() = ShadowSettings.setCanDrawOverlays(true)

    @After
    fun tearDown() {
        scope.cancel()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun run(panel: PanelRepository = repository) {
        scope.launch {
            FloatingPanel(app, FakeBoatRepository(), settings, panel, PanelPermission(app), emptySet(), log).run(appVisible)
        }
    }

    private fun drag(dx: Float, dy: Float) {
        fun touch(action: Int, x: Float, y: Float) =
            MotionEvent.obtain(0, 0, action, x, y, 0).also(window::dispatchTouchEvent).recycle()
        touch(MotionEvent.ACTION_DOWN, 10f, 10f)
        touch(MotionEvent.ACTION_MOVE, 40f, 10f) // pasa el umbral: recién ahí empieza el arrastre
        touch(MotionEvent.ACTION_MOVE, 40f + dx, 10f + dy)
        touch(MotionEvent.ACTION_UP, 40f + dx, 10f + dy)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `aparece al salir de la app y se va al volver, al apagarlo o al cortar`() {
        run()
        assertEquals(1, windows.size)
        appVisible.value = true
        assertEquals(0, windows.size)
        appVisible.value = false
        assertEquals(1, windows.size)
        repository.settings.value = repository.settings.value.copy(enabled = false)
        assertEquals(0, windows.size)
        repository.settings.value = repository.settings.value.copy(enabled = true)
        assertEquals(1, windows.size)
        scope.cancel()
        assertEquals(0, windows.size)
    }

    @Test
    fun `sin permiso no aparece ni se rompe`() {
        ShadowSettings.setCanDrawOverlays(false)
        run()
        assertEquals(0, windows.size)
        assertEquals(listOf("El panel no se muestra: falta el permiso"), log.entries)
    }

    @Test
    fun `la cruz lo cierra hasta la proxima vez que se sale de la app`() {
        run()
        assertEquals(1, windows.size)
        compose.onNodeWithContentDescription("Cerrar").performClick()
        assertEquals(0, windows.size)
        assertTrue("sigue elegido", repository.settings.value.enabled)
        repository.settings.value = repository.settings.value.copy(opacity = 0.5f)
        assertEquals("nada lo trae de vuelta con otra app adelante", 0, windows.size)
        appVisible.value = true
        assertEquals(0, windows.size)
        appVisible.value = false
        assertEquals(1, windows.size)
        assertEquals(listOf("Panel cerrado con la cruz"), log.entries)
    }

    @Test
    fun `no le quita el foco ni los toques a la app de abajo, y la pantalla no se apaga`() {
        run()
        val expected = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        assertEquals(expected, params.flags and expected)
        assertEquals(WindowManager.LayoutParams.WRAP_CONTENT, params.width)
    }

    @Test
    fun `se arrastra, no se sale de la pantalla y recuerda el lugar por orientacion`() {
        run()
        drag(20f, 30f)
        assertEquals(68 to 78, params.x to params.y)
        assertEquals(PanelPlace(68, 78), repository.settings.value.portrait)
        drag(-5_000f, -5_000f)
        assertEquals(PanelPlace(0, 0), repository.settings.value.portrait)

        repository.settings.value = repository.settings.value.copy(landscape = PanelPlace(100, 60))
        RuntimeEnvironment.setQualifiers("+land")
        window.dispatchConfigurationChanged(Configuration(app.resources.configuration))
        assertEquals(100 to 60, params.x to params.y)
    }

    @Test
    fun `el brillo al maximo es una opcion, y de noche no actua`() {
        run()
        assertEquals(1f, params.alpha)
        assertEquals(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE, params.screenBrightness)
        settings.settings.value = settings.settings.value.copy(fullBrightness = true)
        repository.settings.value = repository.settings.value.copy(opacity = 0.5f)
        assertEquals(1, windows.size)
        assertEquals(0.5f, params.alpha)
        assertEquals(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL, params.screenBrightness)
        settings.settings.value = settings.settings.value.copy(night = true)
        assertEquals(1, windows.size)
        assertEquals(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE, params.screenBrightness)
    }

    @Test
    fun `el permiso se pide en los ajustes de Android`() {
        PanelPermission(app).ask()
        val intent = shadowOf(app).nextStartedActivity
        assertEquals("android.settings.action.MANAGE_OVERLAY_PERMISSION", intent.action)
        assertTrue("${intent.data}", intent.data.toString().startsWith("package:"))
        assertNotNull(app)
    }
}
