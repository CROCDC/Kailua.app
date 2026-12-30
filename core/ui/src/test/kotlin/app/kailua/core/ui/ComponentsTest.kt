package app.kailua.core.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.BoatState
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.Measurement
import app.kailua.core.domain.Quality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ComponentsTest {

    @get:Rule
    val compose = createComposeRule()

    private fun colorOf(text: String): Color {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single().layoutInput.style.color
    }

    @Test
    fun `sin dato, viejo y estimado se distinguen`() {
        val boat = BoatState(nowMs = 5_000)
        compose.setContent {
            KailuaTheme(night = false) {
                Column {
                    ReadingRow("COG", null, boat, format = ::bearing)
                    ReadingRow("SOG", Measurement(5.0, 1_000, DataSource.LIVE), boat, format = ::knots)
                    ReadingRow("TWS", Measurement(9.2, 4_000, DataSource.LIVE, Quality.ESTIMATED), boat, format = ::knots)
                }
            }
        }
        compose.onNodeWithText("--", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("TWS (est.)", useUnmergedTree = true).assertIsDisplayed()
        assertNotEquals("4 s sin llegar: atenuado", colorOf("9,2 kn"), colorOf("5,0 kn"))
    }

    @Test
    fun `el cartel solo falta con datos en vivo`() {
        compose.setContent {
            Column { DataSource.entries.forEach { SimulatedBanner(it) } }
        }
        compose.onNodeWithText("SIMULADO").assertIsDisplayed()
        compose.onNodeWithText("SIMULADO · reproduciendo un registro").assertIsDisplayed()
    }

    @Test
    fun `de noche todo es rojo sobre negro`() {
        val night = mutableListOf<Color>()
        compose.setContent {
            KailuaTheme(night = true) {
                val colors = MaterialTheme.colorScheme
                assertEquals(Color.Black, colors.background)
                night += listOf(colors.onBackground, colors.good, colors.warning, colors.error, colors.stale, colors.primary)
            }
        }
        compose.waitForIdle()
        assertTrue(night.isNotEmpty() && night.all { it.red > 0.4f && it.green < 0.3f && it.blue < 0.3f })
    }

    @Test
    fun `el numero grande ocupa su lugar y respeta las mismas reglas`() {
        val boat = BoatState(nowMs = 5_000)
        compose.setContent {
            KailuaTheme(night = false) {
                Column(Modifier.size(300.dp)) {
                    LargeReading("COG", null, boat, Modifier.weight(1f), ::bearing)
                    LargeReading("SOG", Measurement(5.0, 1_000, DataSource.LIVE), boat, Modifier.weight(1f), ::knots)
                    LargeReading(
                        "VMG", Measurement(1.9, 5_000, DataSource.LIVE, Quality.ESTIMATED), boat, Modifier.weight(1f), ::knots,
                    )
                }
            }
        }
        compose.onNodeWithText("--", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("VMG (est.)", useUnmergedTree = true).assertIsDisplayed()
        assertNotEquals("4 s sin llegar: atenuado", colorOf("1,9 kn"), colorOf("5,0 kn"))
    }

    @Test
    fun `cada nivel tiene su color, y sin conexion no acusa al anemometro`() {
        val colors = mutableSetOf<Color>()
        compose.setContent { KailuaTheme(night = false) { Level.entries.forEach { colors += it.color() } } }
        compose.waitForIdle()
        assertEquals(Level.entries.size, colors.size)
        assertEquals(Level.UNKNOWN, BoatSession().anemometerText().level)
    }

    @Test
    fun `el bloque del angulo dice la banda, y en proa ninguna`() {
        val boat = BoatState(nowMs = 5_000)
        fun angle(degrees: Double, atMs: Long = 5_000) = Measurement(degrees, atMs, DataSource.LIVE)
        var night by mutableStateOf(false)
        compose.setContent {
            KailuaTheme(night) {
                Column {
                    LargeAngle("Alto", angle(-33.0), boat, Modifier.size(100.dp))
                    LargeAngle("Ancho", angle(45.0), boat, Modifier.size(300.dp, 80.dp))
                    LargeAngle("Proa", angle(0.2), boat, Modifier.size(100.dp))
                    LargeAngle("Viejo", angle(60.0, atMs = 1_000), boat, Modifier.size(100.dp))
                    LargeAngle("Nada", null, boat, Modifier.size(100.dp))
                }
            }
        }
        listOf(false, true).forEach {
            night = it
            listOf("33°", "BABOR", "45°", "0°", "60°", "--").forEach { text ->
                compose.onNodeWithText(text, useUnmergedTree = true).assertExists(text)
            }
            compose.onAllNodesWithText("ESTRIBOR", useUnmergedTree = true).assertCountEquals(2) // en proa, ninguna
        }
    }

    @Test
    fun `la opcion cambia tocando en cualquier parte del renglon`() {
        var on by mutableStateOf(false)
        compose.setContent { KailuaTheme(night = false) { Toggle("Título", "Explicación", on) { on = it } } }
        compose.onNodeWithText("Explicación").performClick()
        compose.waitForIdle()
        assertTrue(on)
    }
}
