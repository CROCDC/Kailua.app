package app.kailua.feature.panel

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.LinkStatus
import app.kailua.core.domain.panel.PanelSettings
import app.kailua.core.domain.panel.PanelSize
import app.kailua.core.testing.FakeBoatRepository
import app.kailua.core.testing.FakePanelRepository
import app.kailua.core.ui.Indicator
import app.kailua.core.ui.KailuaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSettings

@RunWith(RobolectricTestRunner::class)
class PanelRouteTest {

    @get:Rule
    val compose = createComposeRule()

    private val app: Application = RuntimeEnvironment.getApplication()
    private val repository = FakePanelRepository()
    private val boat = FakeBoatRepository()
    private val viewModel = PanelViewModel(
        repository,
        PanelPermission(app),
        setOf(Indicator("vmg", "VMG") { _, _ -> }, Indicator("tws", "Viento real estimado") { _, _ -> }),
        boat,
    )

    private fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()

    @Test
    fun `lleva a dar el permiso y se da cuenta cuando ya esta`() {
        ShadowSettings.setCanDrawOverlays(false)
        viewModel.checkPermission()
        compose.setContent { PanelRoute(viewModel) }
        tap("Dar el permiso")
        assertNotNull(shadowOf(app).nextStartedActivity)
        ShadowSettings.setCanDrawOverlays(true)
        viewModel.checkPermission()
        compose.onAllNodesWithText("Dar el permiso").assertCountEquals(0)
    }

    @Test
    fun `guarda cada cambio`() {
        compose.setContent { PanelRoute(viewModel) }
        tap("Panel sobre otras apps")
        tap("Grande")
        tap("VMG")
        tap("60 %")
        compose.waitForIdle()
        assertEquals(
            PanelSettings(enabled = false, size = PanelSize.LARGE, opacity = 0.6f, indicators = setOf("vmg")),
            repository.settings.value,
        )
        tap("VMG")
        compose.waitForIdle()
        assertEquals(emptySet<String>(), repository.settings.value.indicators)
    }

    @Test
    fun `muestra como queda, sin confundirse con el panel que flota`() {
        compose.setContent { KailuaTheme(night = false) { PanelRoute(viewModel) } }
        compose.onNodeWithContentDescription("Muestra del panel").performScrollTo().assertIsDisplayed()
        boat.session.value = BoatSession(link = LinkStatus.CONNECTED, recording = setOf("a"))
        tap("VMG")
        tap("Chico")
        compose.onNodeWithContentDescription("Muestra del panel").performScrollTo().assertIsDisplayed()
        // Quien busca la cruz o el botón de minimizar tiene que encontrar solo los del panel de verdad.
        compose.onAllNodesWithContentDescription("Minimizar").assertCountEquals(0)
        compose.onAllNodesWithContentDescription("Cerrar").assertCountEquals(0)
    }
}
