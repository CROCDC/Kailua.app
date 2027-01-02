package app.kailua.feature.settings

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import app.kailua.core.domain.settings.Settings
import app.kailua.core.domain.trips.Mainsail
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.update.CheckForUpdate
import app.kailua.core.domain.update.InstalledVersion
import app.kailua.core.domain.update.Release
import app.kailua.core.testing.FakeSettingsRepository
import app.kailua.core.testing.FakeUpdater
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class SettingsRouteTest {

    @get:Rule
    val compose = createComposeRule()

    private fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()

    private fun back() = compose.onNodeWithContentDescription("Volver").performClick()

    private fun waitForText(text: String) = compose.waitUntil(text, 10_000) {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun `guarda los cambios y vuelve a buscar version`() {
        val repository = FakeSettingsRepository()
        val installed = InstalledVersion("0.1", 7, "abc1234", "https://pagina")
        var latest: Release? = null
        val updater = FakeUpdater()
        shadowOf(RuntimeEnvironment.getApplication().packageManager).setCanRequestPackageInstalls(true)
        val viewModel = SettingsViewModel(repository, CheckForUpdate(installed) { latest }, installed, updater)
        compose.setContent { SettingsRoute(viewModel) }

        tap("Versión")
        waitForText("No se pudo averiguar")
        latest = Release(8, "https://apk")
        tap("Buscar de nuevo")
        waitForText("Instalar el build 8")
        tap("Instalar el build 8")
        assertEquals("apenas aparece, baja sola", listOf(latest), updater.downloads)
        assertEquals(listOf(latest), updater.installs)
        back()

        tap("Tema nocturno")
        tap("Brillo al máximo de día")
        tap("Simulador")
        tap("Alineación del anemómetro")
        tap("1° a estribor")
        back()
        tap("Gateway")
        compose.onNodeWithText("10110").performScrollTo().performTextReplacement("2000")
        tap("Guardar gateway")
        back()
        waitForText("192.168.4.1 : 2000")
        tap("Velas")
        compose.onNode(hasText("Génova 1", substring = true) and hasSetTextAction()).performScrollTo().performTextReplacement(" Génova 1 \n\nTormentín\nTormentín")
        tap("Guardar velas")
        compose.waitForIdle()
        tap("Mayor")
        compose.waitForIdle()
        compose.onNode(hasText("Tormentín") and hasClickAction() and !hasSetTextAction()).performScrollTo().performClick()
        compose.waitForIdle()
        back()
        waitForText("De siempre: Mayor y Tormentín")
        assertEquals(Settings(port = 2000, simulator = true, alignmentDeg = 1.0, night = true, fullBrightness = true, headsails = listOf("Génova 1", "Tormentín"), usualSails = Sails(Mainsail.FULL, "Tormentín")), repository.settings.value)
    }
}
