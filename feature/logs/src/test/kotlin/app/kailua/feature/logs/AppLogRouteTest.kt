package app.kailua.feature.logs

import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.kailua.core.testing.FakeAppLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class AppLogRouteTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val log = FakeAppLog()

    private fun show() = compose.setContent { AppLogRoute(AppLogViewModel(log)) }

    private fun waitForText(text: String) = compose.waitUntil(text, 10_000) {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun tap(text: String) = compose.onNodeWithText(text).performClick()

    @Test
    fun `muestra lo que se anota, en el momento`() {
        show()
        waitForText("Todavía no se anotó nada.")
        log.event("Sin WiFi")
        waitForText("Sin WiFi")
        log.error("Falla", IllegalStateException("rota"))
        waitForText("rota")
    }

    @Test
    fun `se descarga, se comparte y se borra`() {
        log.event("Sin WiFi")
        show()
        waitForText("kailua-app.txt")
        tap("Descargar")
        waitForText("Guardado en Descargas: kailua-app.txt")
        assertEquals(1, log.downloaded.size)
        log.fails = true
        tap("Descargar")
        waitForText("No se pudo guardar kailua-app.txt")

        tap("Compartir")
        @Suppress("DEPRECATION")
        val send = shadowOf(compose.activity).nextStartedActivity.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals("text/plain", send.type)
        @Suppress("DEPRECATION")
        assertEquals(Uri.parse("content://app/kailua-app.txt"), send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))

        tap("Borrar")
        tap("Cancelar")
        assertEquals(1, log.entries.size)
        tap("Borrar")
        tap("Borrarlo")
        waitForText("Borrado: kailua-app.txt")
        assertTrue(log.entries.isEmpty())
    }
}
