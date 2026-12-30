package app.kailua.feature.settings

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import app.kailua.core.domain.settings.Settings
import app.kailua.core.domain.update.CheckForUpdate
import app.kailua.core.domain.update.InstalledVersion
import app.kailua.core.domain.update.Release
import app.kailua.core.testing.FakeSettingsRepository
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SettingsRouteTest {

    @get:Rule
    val compose = createComposeRule()

    private fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()

    private fun waitForText(text: String) = compose.waitUntil(text, 10_000) {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun `guarda los cambios y vuelve a buscar version`() {
        val repository = FakeSettingsRepository()
        val installed = InstalledVersion("0.1", 7, "abc1234", "https://pagina")
        var latest: Release? = null
        val viewModel = SettingsViewModel(repository, CheckForUpdate(installed) { latest }, installed)
        compose.setContent { SettingsRoute(viewModel) }

        waitForText("No se pudo averiguar")
        latest = Release(8, "https://apk")
        tap("Buscar de nuevo")
        waitForText("Descargar build 8")

        tap("Tema nocturno")
        tap("Brillo al máximo de día")
        tap("Simulador")
        tap("1° a estribor")
        compose.onNodeWithText("10110").performScrollTo().performTextReplacement("2000")
        tap("Guardar gateway")
        compose.waitForIdle()
        assertEquals(Settings(port = 2000, simulator = true, alignmentDeg = 1.0, night = true, fullBrightness = false), repository.settings.value)
    }
}
