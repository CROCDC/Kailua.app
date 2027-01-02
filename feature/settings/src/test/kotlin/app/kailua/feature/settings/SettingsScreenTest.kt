package app.kailua.feature.settings

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import app.kailua.core.domain.settings.Settings
import app.kailua.core.domain.trips.Mainsail
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.update.InstalledVersion
import app.kailua.core.domain.update.Release
import app.kailua.core.domain.update.UpdateProgress
import app.kailua.core.domain.update.UpdateStatus
import app.kailua.core.ui.KailuaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w800dp-h1600dp")
class SettingsScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()
    private val actions = SettingsActions(
        setGateway = { host, port -> calls += "$host:$port" },
        setSimulator = { calls += "simulador $it" },
        setAlignment = { calls += "alineación $it" },
        setNight = { calls += "noche $it" },
        setFullBrightness = { calls += "brillo $it" },
        setHeadsails = { calls += "velas $it" },
        setUsualSails = { calls += "siempre ${it.label}" },
        checkForUpdate = { calls += "buscar" },
        install = { calls += "instalar ${it.build}" },
    )
    private val installed = InstalledVersion("0.1", 7, "abc1234", "https://pagina")

    private fun show(settings: Settings = Settings(), update: UpdateStatus? = UpdateStatus.UpToDate, progress: UpdateProgress = UpdateProgress.Idle) = compose.setContent {
        val browser = object : UriHandler {
            override fun openUri(uri: String) { calls += "abrir $uri" }
        }
        CompositionLocalProvider(LocalUriHandler provides browser) {
            KailuaTheme(night = false) { SettingsScreen(settings, installed, update, progress, actions, { Text("AJUSTES DEL PANEL") }, { Text("LO DE NAVIONICS") }) }
        }
    }

    private fun tap(text: String) = compose.onNodeWithText(text).performClick()

    private fun back() = compose.onNodeWithContentDescription("Volver").performClick()

    @Test
    fun `cada ajuste avisa su cambio`() {
        show(Settings(alignmentDeg = -3.0))
        compose.onNodeWithText("3° babor").assertIsDisplayed() // en la lista, lo que vale ahora
        tap("Tema nocturno")
        tap("Brillo al máximo de día")
        tap("Simulador")
        tap("Alineación del anemómetro")
        compose.onNodeWithText("3° babor").assertIsDisplayed()
        tap("1° a babor")
        tap("1° a estribor")
        assertEquals(listOf("noche true", "brillo true", "simulador true", "alineación -4.0", "alineación -2.0"), calls)
        compose.onAllNodesWithText("Simulador").assertCountEquals(0)
        back()
        compose.onNodeWithText("Simulador").assertIsDisplayed()
    }

    @Test
    fun `la alineacion no pasa de media vuelta`() {
        show(Settings(alignmentDeg = 180.0))
        tap("Alineación del anemómetro")
        tap("1° a estribor")
        assertEquals(listOf("alineación 180.0"), calls)
    }

    @Test
    fun `el gateway solo se guarda si cambio y es valido`() {
        show()
        compose.onNodeWithText("192.168.4.1 : 10110").assertIsDisplayed()
        tap("Gateway")
        val save = compose.onNodeWithText("Guardar gateway")
        save.assertIsNotEnabled()
        compose.onNodeWithText("10110").performTextReplacement("99999")
        save.assertIsNotEnabled()
        compose.onNodeWithText("99999").performTextReplacement("2000")
        compose.onNodeWithText("192.168.4.1").performTextReplacement(" 10.0.0.2 ")
        save.performClick()
        assertEquals(listOf("10.0.0.2:2000"), calls)
    }

    @Test
    fun `las velas de siempre y las de proa`() {
        show(Settings(headsails = listOf("Génova 1", "Spinnaker"), usualSails = Sails(Mainsail.FULL, "Génova 1")))
        compose.onNodeWithText("De siempre: Mayor y Génova 1").assertIsDisplayed()
        tap("Velas")
        compose.onNodeWithText("Mayor").assertIsSelected()
        tap("1 rizo")
        compose.onNodeWithContentDescription("Génova 1 al 50 %").performClick()
        compose.onNode(hasText("Spinnaker") and hasClickAction() and !hasSetTextAction()).performClick()
        compose.onNodeWithText("Guardar velas").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextReplacement(" Génova 1 \n\nTormentín\nTormentín")
        tap("Guardar velas")
        assertEquals(listOf("siempre 1 rizo y Génova 1", "siempre Mayor y Génova 1 al 50 %", "siempre Mayor y Spinnaker", "velas [Génova 1, Tormentín]"), calls)
    }

    @Test
    fun `con version nueva ofrece instalarla`() {
        show(update = UpdateStatus.Available(Release(9, "https://apk")))
        compose.onNodeWithText("0.1 · hay una nueva").assertIsDisplayed()
        compose.onNodeWithContentDescription("Revisar").assertIsDisplayed()
        tap("Versión")
        compose.onNodeWithText("0.1 · build 7 (abc1234)").assertIsDisplayed()
        tap("Instalar el build 9")
        tap("Buscar de nuevo")
        assertEquals(listOf("instalar 9", "buscar"), calls)
    }

    @Test
    fun `ya pedida lo cuenta, y no se puede pedir dos veces`() {
        val release = Release(9, "https://apk")
        show(update = UpdateStatus.Available(release), progress = UpdateProgress.Downloading(release, 40, accepted = true))
        tap("Versión")
        compose.onNodeWithText("Descargando el build 9: 40 %").assertIsDisplayed()
        compose.onNodeWithText("Instalar el build 9").assertIsNotEnabled()
    }

    @Test
    fun `descargada o bajando sola, se puede pedir`() {
        val release = Release(9, "https://apk")
        show(update = UpdateStatus.Available(release), progress = UpdateProgress.Ready(release))
        tap("Versión")
        compose.onNodeWithText("Build 9 descargado, listo para instalar.").assertIsDisplayed()
        tap("Instalar el build 9")
        assertEquals(listOf("instalar 9"), calls)
    }

    @Test
    fun `al dia`() {
        show()
        compose.onNodeWithText("0.1 · estás al día").assertIsDisplayed()
        compose.onAllNodesWithContentDescription("Revisar").assertCountEquals(0)
        tap("Versión")
        compose.onNodeWithText("Estás al día.").assertIsDisplayed()
    }

    @Test
    fun `sin internet manda a la pagina`() {
        show(update = UpdateStatus.Unknown)
        tap("Versión")
        tap("Abrir la página de descargas")
        assertEquals(listOf("abrir https://pagina"), calls)
    }

    @Test
    fun `mientras pregunta, lo dice`() {
        show(update = null)
        compose.onNodeWithText("0.1 · buscando actualización…").assertIsDisplayed()
        tap("Versión")
        compose.onNodeWithText("Buscando actualización…").assertIsDisplayed()
        compose.onAllNodesWithText("Buscar de nuevo").assertCountEquals(0)
    }

    @Test
    fun `el panel flotante tiene su pagina, y atras vuelve a la lista`() {
        show()
        compose.onAllNodesWithText("AJUSTES DEL PANEL").assertCountEquals(0)
        tap("Panel flotante")
        compose.onNodeWithText("AJUSTES DEL PANEL").assertIsDisplayed()
        compose.onAllNodesWithText("Tema nocturno").assertCountEquals(0)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Tema nocturno").assertIsDisplayed()
        tap("Ruta de Navionics")
        compose.onNodeWithText("LO DE NAVIONICS").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w1200dp-h800dp")
    fun `en la tablet la pagina se ve al lado de la lista`() {
        show()
        compose.onNodeWithText("AJUSTES DEL PANEL").assertIsDisplayed() // algo hay siempre a la vista
        compose.onNode(hasText("Panel flotante") and hasClickAction()).assertIsSelected()
        compose.onNode(hasText("Gateway") and hasClickAction()).performClick()
        compose.onNodeWithText("Guardar gateway").assertIsDisplayed()
        compose.onNodeWithText("Tema nocturno").assertIsDisplayed()
        compose.onAllNodesWithContentDescription("Volver").assertCountEquals(0)
        compose.onAllNodesWithText("AJUSTES DEL PANEL").assertCountEquals(0)
    }
}
