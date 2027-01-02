package app.kailua.feature.status

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.LinkStatus
import app.kailua.core.testing.FakeBoatRepository
import app.kailua.core.testing.FakeConnection
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StatusRouteTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `sigue a la sesion y maneja la conexion`() {
        val boat = FakeBoatRepository()
        val connection = FakeConnection()
        compose.setContent { StatusRoute(StatusViewModel(boat, connection), onTurnOff = {}) }
        compose.onNodeWithText("Conectar").performClick()
        boat.session.value = BoatSession(link = LinkStatus.CONNECTED)
        compose.onNodeWithText("No se está grabando").assertIsDisplayed()
        compose.onNodeWithText("Desconectar").performClick()
        assertEquals(listOf("encender", "apagar"), connection.calls)
    }
}
