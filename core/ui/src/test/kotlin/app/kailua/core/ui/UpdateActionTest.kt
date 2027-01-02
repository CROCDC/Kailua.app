package app.kailua.core.ui

import android.app.Activity
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.kailua.core.domain.update.Release
import app.kailua.core.domain.update.UpdateProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class UpdateActionTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val release = Release(9, "https://apk")
    private val installs = mutableListOf<Release>()

    private fun allow(allowed: Boolean) =
        shadowOf(compose.activity.packageManager).setCanRequestPackageInstalls(allowed)

    private fun tap() {
        compose.onNodeWithText("Instalar").performClick()
        compose.waitForIdle()
    }

    private fun show() = compose.setContent {
        val install = rememberInstallAction { installs += it }
        Button(onClick = { install(release) }) { Text("Instalar") }
    }

    /** Vuelve de los ajustes de Android. */
    private fun comeBack() {
        val asked = shadowOf(compose.activity).nextStartedActivityForResult.intent
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, asked.action)
        assertEquals("package:${compose.activity.packageName}", asked.dataString)
        compose.runOnUiThread { shadowOf(compose.activity).receiveResult(asked, Activity.RESULT_CANCELED, null) }
        compose.waitForIdle()
    }

    @Test
    fun `con el permiso instala sin preguntar`() {
        allow(true)
        show()
        tap()
        assertEquals(listOf(release), installs)
        assertNull(shadowOf(compose.activity).nextStartedActivityForResult)
    }

    @Test
    fun `sin el permiso lo pide, y sigue solo si se lo dieron`() {
        allow(false)
        show()
        tap()
        comeBack()
        assertEquals(emptyList<Release>(), installs)
        tap()
        allow(true)
        comeBack()
        assertEquals(listOf(release), installs)
    }

    /** Hay equipos que cierran la app al cambiarle ese permiso. */
    @Test
    fun `si Android la cierra mientras se da el permiso, al volver sigue`() {
        allow(false)
        val restore = StateRestorationTester(compose)
        restore.setContent {
            val install = rememberInstallAction { installs += it }
            Button(onClick = { install(release) }) { Text("Instalar") }
        }
        tap()
        restore.emulateSavedInstanceStateRestore()
        allow(true)
        comeBack()
        assertEquals(listOf(release), installs)
    }

    @Test
    fun `cada paso se cuenta en palabras`() {
        assertNull(UpdateProgress.Idle.updateText())
        assertEquals("Descargando el build 9: 40 %", UpdateProgress.Downloading(release, 40).updateText())
        assertEquals("Instalando el build 9. La app se cierra un momento.", UpdateProgress.Installing(release).updateText())
        assertEquals("Android pide que confirmes el build 9.", UpdateProgress.WaitingForConfirmation(release).updateText())
        assertEquals("No se pudo actualizar: se canceló.", UpdateProgress.Failed(release, "se canceló").updateText())
        assertEquals(
            "Build 9 descargado. Se instala cuando te desconectes del barco.",
            UpdateProgress.WaitingToLeaveBoat(release, accepted = true).updateText(),
        )
        assertEquals(
            "Build 9 descargado. Se puede instalar cuando te desconectes del barco.",
            UpdateProgress.WaitingToLeaveBoat(release).updateText(),
        )
        assertEquals("Build 9 descargado, listo para instalar.", UpdateProgress.Ready(release).updateText())
    }
}
