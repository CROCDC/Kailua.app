package app.kailua.feature.navionics

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import app.kailua.core.testing.FakeAppLog
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.ShadowAccessibilityNodeInfo
import org.robolectric.util.ReflectionHelpers

/** Robolectric no busca por nombre: Android se lo pregunta a la otra app, y acá no hay otra app. */
@Implements(AccessibilityNodeInfo::class)
class ShadowScreen : ShadowAccessibilityNodeInfo() {
    @RealObject
    private lateinit var node: AccessibilityNodeInfo

    @Implementation
    fun findAccessibilityNodeInfosByViewId(name: String): List<AccessibilityNodeInfo> =
        (0 until node.childCount).map { node.getChild(it) }.filter { it.viewIdResourceName == name }
}

/** Pantallas de Navionics, con los nombres de vista que tiene la 24.5.1. */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [ShadowScreen::class])
class NavionicsServiceTest {

    private class View(val name: String, val selected: Boolean = false, val visible: Boolean = true)

    private val log = FakeAppLog()
    private val watch = NavionicsWatch(log)
    private val controller = Robolectric.buildService(NavionicsService::class.java)
    private val service = controller.get()

    @Before
    fun setUp() {
        // Acá no hay una app de Hilt que lo arme: eso lo prueba `app`.
        ReflectionHelpers.setField(NavionicsService::class.java.superclass, service, "injected", true)
        service.watch = watch
        controller.create()
    }

    @After
    fun tearDown() {
        controller.destroy()
    }

    private fun window(id: Int, app: String, vararg views: View): AccessibilityWindowInfo {
        fun node(view: View?) = AccessibilityNodeInfo().apply {
            packageName = app
            isVisibleToUser = view?.visible ?: true
            isSelected = view?.selected ?: false
            view?.let { viewIdResourceName = "$app:id/${it.name}" }
        }
        val root = node(null)
        views.forEach { shadowOf(root).addChild(node(it)) }
        return AccessibilityWindowInfo().also {
            shadowOf(it).setId(id)
            shadowOf(it).setRoot(root)
        }
    }

    private fun show(vararg windows: AccessibilityWindowInfo) = shadowOf(service as AccessibilityService).setWindows(windows.toList())

    private fun changed(window: Int, app: String = NAVIONICS) {
        val event = AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED).apply { packageName = app }
        shadowOf(event).setWindowId(window)
        service.onAccessibilityEvent(event)
    }

    private fun waitFor(navigating: Boolean?) {
        val limit = System.nanoTime() + 10_000_000_000
        while (watch.navigating.value != navigating) {
            check(System.nanoTime() < limit) { "Quedó en ${watch.navigating.value}" }
            Thread.sleep(5)
        }
    }

    private fun map(vararg views: View) = window(7, NAVIONICS, *views).root.isNavigating()

    @Test
    fun `el trazado en curso se ve en su boton`() {
        assertEquals(true, map(View("routeButton"), View("trackButton", selected = true)))
        assertEquals(false, map(View("routeButton"), View("trackButton")))
    }

    @Test
    fun `la ruta activa se ve en su consola, en el telefono y en la tablet`() {
        assertEquals(true, map(View("trackButton"), View("routeButton", selected = true), View("route_navigation_console")))
        assertEquals(true, map(View("trackButton"), View("routeButton", selected = true), View("route_navigation_hd_console")))
        assertEquals("la tablet la deja escondida", false, map(View("trackButton"), View("routeButton"), View("route_navigation_hd_console", visible = false)))
    }

    @Test
    fun `lo que no se puede saber no cambia lo que se sabia`() {
        assertNull("una ruta a la vista, que puede no ser activa", map(View("trackButton"), View("routeButton", selected = true)))
        assertNull("un menú", map(View("otra_cosa")))
        assertNull(map())
    }

    @Test
    fun `mira solo la ventana de Navionics que cambio, y se queda con lo ultimo`() {
        val kailua = window(1, "app.kailua", View("trackButton", selected = true))
        show(kailua, window(7, NAVIONICS, View("routeButton"), View("trackButton", selected = true)))
        changed(window = 1, app = "app.kailua")
        changed(window = 99)
        Thread.sleep(100)
        assertNull(watch.navigating.value)

        changed(window = 7)
        waitFor(true)
        assertNotNull(watch.lastNavigatingMs.value)
        show(kailua, window(8, NAVIONICS, View("menu")))
        changed(window = 8)
        Thread.sleep(100)
        assertEquals("el menú no dice nada", true, watch.navigating.value)

        show(kailua, window(7, NAVIONICS, View("routeButton"), View("trackButton")))
        changed(window = 7)
        waitFor(false)
        assertNull(watch.lastNavigatingMs.value)
        assertEquals(listOf("Navionics: hay una ruta activa o un trazado en curso", "Navionics: sin ruta ni trazado"), log.entries)
    }

    @Test
    fun `sin el permiso se olvida`() {
        watch.saw(true)
        watch.saw(true)
        assertEquals("se anota una vez", 1, log.entries.size)
        service.onInterrupt()
        service.onUnbind(Intent())
        assertNull(watch.navigating.value)
        assertNull(watch.lastNavigatingMs.value)
    }
}
