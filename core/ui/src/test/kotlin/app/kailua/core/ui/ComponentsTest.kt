package app.kailua.core.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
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
import app.kailua.core.domain.river.WindReading
import app.kailua.core.domain.trips.Mainsail
import app.kailua.core.domain.trips.Sails
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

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
                    ValueRow("Presión", "1013,2 hPa")
                }
            }
        }
        compose.onNodeWithText("--", useUnmergedTree = true).assertIsDisplayed()
        compose.onAllNodesWithText("est.", useUnmergedTree = true).assertCountEquals(1)
        compose.onNodeWithText("1013,2 hPa", useUnmergedTree = true).assertIsDisplayed()
        assertNotEquals("4 s sin llegar: atenuado", colorOf("9,2 kn"), colorOf("5,0 kn"))
    }

    @Test
    fun `el cartel solo falta con datos en vivo`() {
        var night by mutableStateOf(false)
        compose.setContent {
            KailuaTheme(night) { Column { DataSource.entries.forEach { SimulatedBanner(it) } } }
        }
        listOf(false, true).forEach {
            night = it
            compose.onNodeWithText("SIMULADO").assertIsDisplayed()
            compose.onNodeWithText("SIMULADO · reproduciendo un registro").assertIsDisplayed()
        }
    }

    @Test
    fun `de noche todo es rojo sobre negro`() {
        val night = mutableListOf<Color>()
        compose.setContent {
            KailuaTheme(night = true) {
                val colors = MaterialTheme.colorScheme
                assertEquals(Color.Black, colors.background)
                assertTrue(colors.isNight)
                night += listOf(
                    colors.onBackground, colors.onSurfaceVariant, colors.alert, colors.error, colors.stale, colors.primary,
                    colors.port, colors.starboard, colors.outlineVariant,
                )
                assertTrue("lo que no se enciende apenas se nota", listOf(colors.track, colors.hull).all { it.red < 0.2f && it.green < 0.05f })
            }
        }
        compose.waitForIdle()
        assertTrue(night.isNotEmpty() && night.all { it.red > 0.3f && it.green < 0.3f && it.blue < 0.3f })
    }

    @Test
    fun `de dia cada color dice una sola cosa`() {
        compose.setContent {
            KailuaTheme(night = false) {
                val colors = MaterialTheme.colorScheme
                val meanings = listOf(colors.onSurface, colors.primary, colors.port, colors.starboard, colors.alert, colors.stale)
                assertEquals(meanings.size, meanings.distinct().size)
                assertEquals(Color.White, colors.background)
                assertTrue(colors.onAlert != colors.alert && colors.track != colors.hull)
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `el numero grande ocupa su lugar y respeta las mismas reglas`() {
        val boat = BoatState(nowMs = 5_000)
        compose.setContent {
            KailuaTheme(night = false) {
                Column(Modifier.size(300.dp)) {
                    LargeReading("COG", null, boat, Modifier.weight(1f), unit = "°", format = ::bearing)
                    LargeReading("SOG", Measurement(5.0, 1_000, DataSource.LIVE), boat, Modifier.weight(1f), unit = "kn", format = ::decimal)
                    LargeReading("VMG", Measurement(1.9, 5_000, DataSource.LIVE, Quality.ESTIMATED), boat, Modifier.weight(1f), unit = "kn", format = ::decimal)
                    LargeReading("TWS", Measurement(9.0, 5_000, DataSource.LIVE, Quality.ESTIMATED), boat, Modifier.weight(1f), markEstimated = false, format = ::decimal)
                }
            }
        }
        compose.onNodeWithText("--", useUnmergedTree = true).assertIsDisplayed() // sin unidad: no hay nada que medir
        compose.onAllNodesWithText("est.", useUnmergedTree = true).assertCountEquals(1) // el grupo de TWS ya lo dice
        compose.onNodeWithText("hace 4 s", useUnmergedTree = true).assertIsDisplayed()
        compose.onAllNodesWithText("hace", substring = true, useUnmergedTree = true).assertCountEquals(1)
        assertNotEquals("4 s sin llegar: atenuado", colorOf("1,9 kn"), colorOf("5,0 kn"))
    }

    /** Con letras de verdad: la cifra aprovecha el alto, sin el aire que la letra le reserva arriba. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "mdpi")
    fun `la cifra llena el alto que tiene`() {
        val boat = BoatState(nowMs = 5_000)
        compose.setContent {
            KailuaTheme(night = false) {
                LargeReading("SOG", Measurement(5.0, 5_000, DataSource.LIVE), boat, Modifier.size(400.dp, 126.dp), unit = "kn", format = ::decimal)
            }
        }
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("5,0 kn", useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        val size = results.single().size.height / 1.2f // el renglón de Barlow mide 1,2 veces la letra
        assertTrue("en 100 de alto entra una cifra de más de 100: $size", size in 105f..115f)
    }

    @Test
    fun `cada nivel tiene su marca, y sin conexion no acusa al anemometro`() {
        compose.setContent { KailuaTheme(night = false) { Column { Level.entries.forEach { LevelBadge(it) } } } }
        compose.onNodeWithContentDescription("Bien").assertIsDisplayed()
        compose.onAllNodesWithContentDescription("Revisar").assertCountEquals(2)
        assertEquals(Level.UNKNOWN, BoatSession().anemometerText().level)
    }

    @Test
    fun `el angulo dice la banda con su color, y en proa ninguna`() {
        val boat = BoatState(nowMs = 5_000)
        fun angle(degrees: Double, atMs: Long = 5_000) = Measurement(degrees, atMs, DataSource.LIVE)
        var night by mutableStateOf(false)
        compose.setContent {
            KailuaTheme(night) {
                Column {
                    LargeAngle("Babor", angle(-33.0), boat, Modifier.size(100.dp))
                    LargeAngle("Estribor", angle(45.0), boat, Modifier.size(300.dp, 80.dp))
                    LargeAngle("Proa", angle(0.2), boat, Modifier.size(100.dp))
                    LargeAngle("Viejo", angle(60.0, atMs = 1_000), boat, Modifier.size(100.dp))
                    LargeAngle("Nada", null, boat, Modifier.size(100.dp))
                }
            }
        }
        listOf(false, true).forEach {
            night = it
            listOf("33°", "babor", "45°", "0°", "Proa", "60°", "--", "Nada", "hace 4 s").forEach { text ->
                compose.onNodeWithText(text, useUnmergedTree = true).assertExists(text)
            }
            compose.onAllNodesWithText("estribor", useUnmergedTree = true).assertCountEquals(2) // en proa, ninguna
            compose.onAllNodesWithText("Babor", useUnmergedTree = true).assertCountEquals(0) // la banda va en el lugar del título
        }
    }

    @Test
    fun `la opcion cambia tocando en cualquier parte del renglon`() {
        var on by mutableStateOf(false)
        compose.setContent { KailuaTheme(night = false) { Toggle("Título", "Explicación", on, KailuaIcons.Moon) { on = it } } }
        compose.onNodeWithText("Explicación").performClick()
        compose.waitForIdle()
        assertTrue(on)
    }

    @Test
    fun `los botones avisan una vez por toque, y apagados ninguna`() {
        val taps = mutableListOf<String>()
        compose.setContent {
            KailuaTheme(night = false) {
                Column {
                    BigButton("Empezar", selected = true, icon = KailuaIcons.Play) { taps += "empezar" }
                    BigButton("Guardar", selected = false, enabled = false) { taps += "guardar" }
                    QuietButton("Anotar", icon = KailuaIcons.Pencil) { taps += "anotar" }
                    QuietButton("Borrar", enabled = false) { taps += "borrar" }
                    IconButton(KailuaIcons.Back, "Volver") { taps += "volver" }
                    ListRow("Gateway", "192.168.4.1", icon = KailuaIcons.Wifi) { taps += "gateway" }
                    ListRow("Velas", null, selected = true) { taps += "velas" }
                }
            }
        }
        compose.onNodeWithText("Empezar").assertIsSelected().performClick()
        compose.onNodeWithText("Guardar").assertIsNotEnabled().performClick()
        compose.onNodeWithText("Anotar").performClick()
        compose.onNodeWithText("Borrar").assertIsNotEnabled().performClick()
        compose.onNodeWithContentDescription("Volver").performClick()
        compose.onNodeWithText("192.168.4.1").performClick()
        compose.onNodeWithText("Velas").assertIsSelected().performClick()
        assertEquals(listOf("empezar", "anotar", "volver", "gateway", "velas"), taps)
    }

    @Test
    fun `de pocas opciones se elige una con un toque`() {
        var chosen by mutableStateOf("Mediano")
        var changes = 0
        compose.setContent {
            KailuaTheme(night = false) {
                Segmented(listOf("Chico", "Mediano", "Muy grande"), chosen, { it }, Modifier.width(300.dp)) {
                    chosen = it
                    changes++
                }
            }
        }
        compose.onNodeWithText("Mediano").assertIsSelected().performClick()
        compose.onNodeWithText("Chico").assertIsNotSelected().performClick()
        compose.onNodeWithText("Chico").assertIsSelected()
        assertEquals("tocar la elegida no cambia nada", 1, changes)
        assertEquals(listOf(true, true, false, false, false), listOf("Sin mayor", "Fuera de borda", "Génova 1", "A motor", "Spinnaker").map { it.wrapsWell() })
    }

    @Test
    fun `los rizos no se eligen, pero los de una salida vieja se ven`() {
        var sails by mutableStateOf(Sails(Mainsail.REEF_1, "Génova 1", 60))
        compose.setContent {
            KailuaTheme(night = false) { SailChoice(sails, listOf("Génova 1"), Modifier.width(340.dp)) { sails = it } }
        }
        compose.onNodeWithText("1 rizo").assertIsSelected()
        compose.onNodeWithText("60 %").assertIsSelected()
        compose.onAllNodesWithText("2 rizos").assertCountEquals(0)
        compose.onNodeWithText("Mayor entera").performClick()
        compose.waitForIdle()
        assertEquals(Sails(Mainsail.FULL, "Génova 1", 60), sails)
        compose.onAllNodesWithText("1 rizo").assertCountEquals(0)
    }

    @Test
    fun `las velas se cambian con un toque, y la que ya no esta en la lista se sigue viendo`() {
        var sails by mutableStateOf(Sails(Mainsail.FULL, "Tormentín"))
        compose.setContent {
            KailuaTheme(night = false) {
                SailChoice(sails, listOf("Génova 1", "Génova 2", "Spinnaker", "Código 0", "Gennaker"), Modifier.width(340.dp)) { sails = it }
            }
        }
        compose.onNodeWithText("Tormentín").assertIsSelected()
        compose.onNodeWithContentDescription("Tormentín al 25 %").performClick()
        compose.onNodeWithContentDescription("Mayor al 75 %").performClick()
        compose.waitForIdle()
        assertEquals(Sails(Mainsail.FURLED_75, "Tormentín", 25), sails)
        compose.onNodeWithText("Génova 2").performClick()
        compose.waitForIdle()
        assertEquals("otra se abre entera", Sails(Mainsail.FURLED_75, "Génova 2"), sails)
        compose.onAllNodesWithText("Tormentín").assertCountEquals(0)
        compose.onNodeWithText("Sin proa").performClick()
        compose.onNodeWithText("Sin mayor").performClick()
        compose.waitForIdle()
        assertEquals(Sails(), sails)
        compose.onNodeWithText("Gennaker").assertIsDisplayed()
    }

    @Test
    fun `una pregunta se contesta con uno de dos botones`() {
        val answers = mutableListOf<String>()
        compose.setContent {
            KailuaTheme(night = true) {
                KailuaDialog("¿Borrar?", "No se puede recuperar.", "Borrarlo", "Cancelar", { answers += "sí" }, { answers += "no" }, KailuaIcons.Trash)
            }
        }
        compose.onNodeWithText("No se puede recuperar.").assertIsDisplayed()
        compose.onNodeWithText("Borrarlo").performClick()
        compose.onNodeWithText("Cancelar").performClick()
        assertEquals(listOf("sí", "no"), answers)
    }

    @Test
    fun `un aviso dice que pasa y que hacer, y un numero de resumen lleva su unidad`() {
        compose.setContent {
            KailuaTheme(night = false) {
                Column {
                    AlertBox("Sin viento", "Revisá el anemómetro.")
                    AlertBox("Sin grabar", null)
                    PanelBox(Modifier.height(40.dp)) { Text("Adentro") }
                    Figure("Distancia", "11,4", unit = "mn")
                    Figure("Duración", "2 h 30")
                    EstimatedMark()
                }
            }
        }
        listOf("Sin viento", "Revisá el anemómetro.", "Sin grabar", "Adentro", "11,4 mn", "Distancia", "2 h 30", "est.").forEach {
            compose.onNodeWithText(it, useUnmergedTree = true).assertIsDisplayed()
        }
    }

    @Test
    fun `la tabla de viento dice el dia solo si no es todo de hoy, y marca la hora en curso`() {
        val now = java.time.LocalDate.of(2027, 1, 3).atTime(22, 30).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val hours = listOf(0, 3, 6).map { WindReading(now - 90 * 60_000L + it * 3_600_000L, 12.4, if (it == 0) null else 18.0, if (it == 3) null else 48.0) }
        var shown by mutableStateOf(hours)
        compose.setContent { KailuaTheme(night = false) { WindTable(shown, now, current = hours[0]) } }
        listOf("hoy", "mañana", "21 h", "0 h", "3 h").forEach { compose.onNodeWithText(it, useUnmergedTree = true).assertIsDisplayed() }
        compose.onAllNodesWithText("12", useUnmergedTree = true).assertCountEquals(3)
        compose.onAllNodesWithText("18", useUnmergedTree = true).assertCountEquals(2)
        assertNotEquals(colorOf("21 h"), colorOf("0 h"))
        shown = hours.take(1)
        compose.onAllNodesWithText("hoy", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `todos los iconos se pueden dibujar`() {
        val icons = with(KailuaIcons) {
            listOf(
                Sailboat, Route, Gauge, Sliders, Moon, Sun, Pencil, Flag, Share, Trash, ChevronRight, ChevronUp, ChevronDown, Check,
                Alert, Wifi, Wind, Satellite, RadioTower, Close, Minus, Play, Download, Window, Refresh, Back, Record, Upload,
                Compass, Pause, Thermometer, SquarePlus, ArrowUp, ArrowDown, Waves,
            )
        }
        assertEquals(icons.size, icons.distinct().size)
        assertTrue(icons.all { it.defaultWidth == 24.dp && it.root.size > 0 })
    }
}
