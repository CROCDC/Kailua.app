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

    private fun pass(seconds: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))
        compose.waitForIdle()
    }

    private fun become(now: UpdateProgress) {
        updater.progress.value = now
        compose.waitForIdle()
    }

    @Test
    fun `al abrir baja la nueva sin preguntar, y pregunta recien para instalarla`() {
        start(newer)
        assertEquals(listOf(newer), updater.downloads)
        listOf(UpdateProgress.Downloading(newer, 40), UpdateProgress.WaitingToLeaveBoat(newer)).forEach {
            become(it)
            pass(60)
            assertNoDialog()
            compose.onAllNodesWithText("uild 9", substring = true).assertCountEquals(0)
        }
        become(UpdateProgress.Ready(newer))
        pass(11)
        compose.onNodeWithText("El build 9 ya está descargado", substring = true).assertIsDisplayed()
        assertEquals(emptyList<Release>(), updater.installs)
        compose.onNodeWithText("Instalar").performClick()
        assertEquals(listOf(newer), updater.installs)
        become(UpdateProgress.Installing(newer))
        assertNoDialog()
    }

    @Test
    fun `a bordo el cartel no aparece mientras encuentra el barco, y se va si se conecta`() {
        start(newer)
        become(UpdateProgress.Ready(newer))
        pass(5)
        assertNoDialog()
        become(UpdateProgress.WaitingToLeaveBoat(newer))
        pass(60)
        assertNoDialog()
        become(UpdateProgress.Ready(newer))
        pass(11)
        compose.onNodeWithText("Instalar").assertIsDisplayed()
        become(UpdateProgress.WaitingToLeaveBoat(newer))
        assertNoDialog()
    }

    @Test
    fun `ahora no es ahora no, hasta que salga otra`() {
        start(newer)
        become(UpdateProgress.Ready(newer))
        pass(11)
        compose.onNodeWithText("Ahora no").performClick()
        compose.waitForIdle()
        assertNoDialog()
        become(UpdateProgress.WaitingToLeaveBoat(newer))
        become(UpdateProgress.Ready(newer))
        pass(60)
        assertNoDialog()
        assertEquals(emptyList<Release>(), updater.installs)
        become(UpdateProgress.Ready(Release(10, "https://apk")))
        pass(11)
        compose.onNodeWithText("El build 10", substring = true).assertIsDisplayed()
    }

    @Test
    fun `al dia no molesta ni baja nada`() {
        start(Release(8, "https://apk"))
        pass(7200)
        assertNoDialog()
        assertEquals(1, checks)
        assertEquals(emptyList<Release>(), updater.downloads)
    }

    @Test
    fun `sin internet no dice nada, e insiste cada vez menos hasta que hay`() {
        start(null, null, null, null, null, newer)
        pass(60)
        assertEquals(4, checks)
        pass(1700)
        assertEquals(4, checks)
        pass(200)
        assertEquals(5, checks)
        assertNoDialog()
        become(UpdateProgress.WaitingToLeaveBoat(newer))
        pass(1800)
        assertEquals(listOf(newer), updater.downloads)
        pass(7200)
        assertEquals("con bajarla alcanza", 6, checks)
    }

    @Test
    fun `si la descarga falla la vuelve a intentar, sin avisar`() {
        updater.progress.value = UpdateProgress.Failed(newer, "falló la conexión")
        start(newer)
        compose.onAllNodesWithText("No se pudo actualizar", substring = true).assertCountEquals(0)
        assertEquals(1, updater.downloads.size)
        pass(6)
        assertEquals(2, updater.downloads.size)
        become(UpdateProgress.Ready(newer))
        pass(7200)
        assertEquals(3, updater.downloads.size)
    }

    @Test
    fun `dicho que si, cuenta como viene, y si falla se reintenta`() {
        updater.progress.value = UpdateProgress.Downloading(newer, 40, accepted = true)
        start(newer)
        assertNoDialog()
        compose.onNodeWithText("Descargando el build 9: 40 %").assertIsDisplayed()
        become(UpdateProgress.WaitingToLeaveBoat(newer, accepted = true))
        compose.onNodeWithText("Se instala cuando te desconectes del barco", substring = true).assertIsDisplayed()
        become(UpdateProgress.Installing(newer))
        compose.onNodeWithText("Instalando el build 9", substring = true).assertIsDisplayed()
        become(UpdateProgress.WaitingForConfirmation(newer))
        compose.onNodeWithText("Confirmar").performClick()
        assertEquals(1, updater.confirmations)
        become(UpdateProgress.Failed(newer, "no hay lugar en el equipo", accepted = true))
        pass(7200)
        compose.onNodeWithText("No se pudo actualizar: no hay lugar en el equipo.").assertIsDisplayed()
        assertEquals("el aviso queda: no la pisa otra descarga", 1, updater.downloads.size)
        compose.onNodeWithText("Reintentar").performClick()
        assertEquals(listOf(newer), updater.installs)
    }
}
