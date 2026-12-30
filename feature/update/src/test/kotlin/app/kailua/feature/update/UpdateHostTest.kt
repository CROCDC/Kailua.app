package app.kailua.feature.update

import android.os.Looper
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.kailua.core.domain.update.CheckForUpdate
import app.kailua.core.domain.update.InstalledVersion
import app.kailua.core.domain.update.Release
import app.kailua.core.domain.update.UpdateProgress
import app.kailua.core.testing.FakeUpdater
import app.kailua.core.ui.KailuaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class UpdateHostTest {

    @get:Rule
    val compose = createComposeRule()

    private val updater = FakeUpdater()
    private val installed = InstalledVersion("0.4", 8, "abc1234", "https://pagina")
    private val newer = Release(9, "https://apk")

    private var checks = 0

    private fun start(vararg answers: Release?) {
        shadowOf(RuntimeEnvironment.getApplication().packageManager).setCanRequestPackageInstalls(true)
        val viewModel = UpdateViewModel(CheckForUpdate(installed) { answers[minOf(checks++, answers.lastIndex)] }, updater)
        compose.setContent { KailuaTheme(night = false) { UpdateHost(viewModel) } }
    }

    private fun assertNoDialog() = compose.onAllNodesWithText("Hay una versión nueva").assertCountEquals(0)

    @Test
    fun `al arrancar ofrece la nueva, y aceptar alcanza`() {
        start(newer)
        compose.onNodeWithText("Build 9", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Actualizar").performClick()
        assertEquals(listOf(newer), updater.calls)
        assertNoDialog()
    }

    @Test
    fun `ahora no es ahora no`() {
        start(newer)
        compose.onNodeWithText("Ahora no").performClick()
        assertNoDialog()
        assertEquals(emptyList<Release>(), updater.calls)
    }

    @Test
    fun `al dia no molesta`() {
        start(Release(8, "https://apk"))
        assertNoDialog()
    }

    private fun pass(seconds: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))
        compose.waitForIdle()
    }

    @Test
    fun `sin internet no dice nada, y al minuto deja de insistir`() {
        start(null)
        assertNoDialog()
        pass(60)
        assertEquals(4, checks)
        pass(3600)
        assertEquals(4, checks)
        assertNoDialog()
    }

    @Test
    fun `si la red levanta despues de abrir la app, la ofrece igual`() {
        start(null, null, newer)
        pass(10)
        assertNoDialog()
        pass(15)
        compose.onNodeWithText("Build 9", substring = true).assertIsDisplayed()
        pass(60)
        assertEquals("con la respuesta alcanza", 3, checks)
    }

    @Test
    fun `cuenta como viene, y si falla se reintenta`() {
        updater.progress.value = UpdateProgress.Downloading(newer, 40)
        start(newer)
        assertNoDialog()
        compose.onNodeWithText("Descargando el build 9: 40 %").assertIsDisplayed()
        updater.progress.value = UpdateProgress.WaitingToLeaveBoat(newer)
        compose.onNodeWithText("Se instala cuando te desconectes del barco", substring = true).assertIsDisplayed()
        updater.progress.value = UpdateProgress.Installing(newer)
        compose.onNodeWithText("Instalando el build 9", substring = true).assertIsDisplayed()
        updater.progress.value = UpdateProgress.WaitingForConfirmation(newer)
        compose.onNodeWithText("Confirmar").performClick()
        assertEquals(1, updater.confirmations)
        updater.progress.value = UpdateProgress.Failed(newer, "no hay lugar en el equipo")
        compose.onNodeWithText("No se pudo actualizar: no hay lugar en el equipo.").assertIsDisplayed()
        compose.onNodeWithText("Reintentar").performClick()
        assertEquals(listOf(newer), updater.calls)
    }
}
