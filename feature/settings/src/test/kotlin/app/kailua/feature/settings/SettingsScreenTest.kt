package app.kailua.feature.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import app.kailua.core.domain.settings.Settings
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
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private val actions = SettingsActions(
        setGateway = { host, port -> calls += "$host:$port" },
        setSimulator = { calls += "simulador $it" },
        setAlignment = { calls += "alineación $it" },
        setNight = { calls += "noche $it" },
        checkForUpdate = { calls += "buscar" },
        update = { calls += "actualizar ${it.build}" },
    )
    private val installed = InstalledVersion("0.1", 7, "abc1234", "https://pagina")

    private fun show(settings: Settings = Settings(), update: UpdateStatus? = UpdateStatus.UpToDate, progress: UpdateProgress = UpdateProgress.Idle) = compose.setContent {
        val browser = object : UriHandler {
            override fun openUri(uri: String) { calls += "abrir $uri" }
        }
        CompositionLocalProvider(LocalUriHandler provides browser) {
            KailuaTheme(night = false) { SettingsScreen(settings, installed, update, progress, actions) }
        }
    }

    private fun tap(text: String) = compose.onNodeWithText(text).performClick()

    @Test
    fun `cada ajuste avisa su cambio`() {
        show(Settings(alignmentDeg = -3.0))
        compose.onNodeWithText("3° babor").assertIsDisplayed()
        tap("Tema nocturno")
        tap("Simulador")
        tap("1° a babor")
        tap("1° a estribor")
        assertEquals(listOf("noche true", "simulador true", "alineación -4.0", "alineación -2.0"), calls)
    }

    @Test
    fun `el gateway solo se guarda si cambio y es valido`() {
        show()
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
    fun `con version nueva ofrece bajarla`() {
        show(update = UpdateStatus.Available(Release(9, "https://apk")))
        compose.onNodeWithText("0.1 · build 7 (abc1234)").assertIsDisplayed()
        tap("Actualizar al build 9")
        tap("Buscar de nuevo")
        assertEquals(listOf("actualizar 9", "buscar"), calls)
    }

    @Test
    fun `mientras actualiza lo cuenta, y no se puede pedir dos veces`() {
        val release = Release(9, "https://apk")
        show(update = UpdateStatus.Available(release), progress = UpdateProgress.Downloading(release, 40))
        compose.onNodeWithText("Descargando el build 9: 40 %").assertIsDisplayed()
        compose.onNodeWithText("Actualizar al build 9").assertIsNotEnabled()
    }

    @Test
    fun `al dia`() {
        show()
        compose.onNodeWithText("Estás al día.").assertIsDisplayed()
    }

    @Test
    fun `sin internet manda a la pagina`() {
        show(update = UpdateStatus.Unknown)
        tap("Abrir la página de descargas")
        assertEquals(listOf("abrir https://pagina"), calls)
    }

    @Test
    fun `mientras pregunta, lo dice`() {
        show(update = null)
        compose.onNodeWithText("Buscando actualización…").assertIsDisplayed()
    }
}
