package app.kailua.feature.navionics

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.kailua.core.testing.FakeAppLog
import app.kailua.core.ui.KailuaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
class NavionicsRouteTest {

    @get:Rule
    val compose = createComposeRule()

    private val app: Application = RuntimeEnvironment.getApplication()
    private val watch = NavionicsWatch(FakeAppLog())
    private val viewModel = NavionicsViewModel(NavionicsPermission(app), watch)

    private fun enable(vararg packages: String) {
        val services = packages.map { name ->
            val service = ResolveInfo().apply { serviceInfo = ServiceInfo().apply { packageName = name } }
            AccessibilityServiceInfo().also { ReflectionHelpers.setField(it, "mResolveInfo", service) } // lo llena Android
        }
        shadowOf(app.getSystemService(AccessibilityManager::class.java)).setEnabledAccessibilityServiceList(services)
        viewModel.checkPermission()
    }

    private fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()

    @Test
    fun `lleva a dar el permiso, y se da cuenta cuando ya esta`() {
        enable("otra.app")
        compose.setContent { KailuaTheme(night = false) { NavionicsRoute(viewModel) } }
        compose.onNodeWithText("En Accesibilidad, entrá a «Kailua: ver la ruta de Navionics» y prendelo.").assertExists()
        tap("Abrir Accesibilidad")
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, shadowOf(app).nextStartedActivity.action)
        tap("Abrir las aplicaciones")
        assertEquals(Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS, shadowOf(app).nextStartedActivity.action)

        enable("otra.app", app.packageName)
        compose.onAllNodesWithText("Falta un permiso").assertCountEquals(0)
        compose.onAllNodesWithText("Si dice «Configuración restringida»").assertCountEquals(0)
        compose.onNodeWithText("Nada todavía. Abrí Navionics con Kailua conectada.").assertExists()
        watch.saw(true)
        compose.onNodeWithText("Una ruta activa o un trazado en curso.").assertExists()
        watch.saw(false)
        compose.onNodeWithText("Ni ruta activa ni trazado.").assertExists()
    }

    @Test
    fun `si el equipo no tiene la lista de apps, abre los ajustes`() {
        shadowOf(app).checkActivities(true) // como Android: lo que no existe, falla
        val settings = ComponentName("com.android.settings", "Ajustes")
        shadowOf(app.packageManager).addActivityIfNotPresent(settings)
        shadowOf(app.packageManager).addIntentFilterForActivity(
            settings,
            IntentFilter(Settings.ACTION_SETTINGS).apply { addCategory(Intent.CATEGORY_DEFAULT) },
        )
        viewModel.openApps()
        assertEquals(Settings.ACTION_SETTINGS, shadowOf(app).nextStartedActivity.action)
    }

    /** Lo que Android le deja ver, según lo que declara. */
    @Test
    fun `solo puede mirar Navionics`() {
        val declared = app.packageManager.getServiceInfo(ComponentName(app, NavionicsService::class.java), PackageManager.GET_META_DATA)
        assertEquals("android.permission.BIND_ACCESSIBILITY_SERVICE", declared.permission)
        val xml = declared.loadXmlMetaData(app.packageManager, "android.accessibilityservice")
        assertNotNull(xml)
        while (xml.name != "accessibility-service") xml.next()
        fun value(name: String) = xml.getAttributeValue("http://schemas.android.com/apk/res/android", name)
        assertEquals(NAVIONICS, value("packageNames"))
        assertTrue(value("canRetrieveWindowContent").toBoolean())
        assertFalse(value("canPerformGestures").toBoolean())
    }
}
