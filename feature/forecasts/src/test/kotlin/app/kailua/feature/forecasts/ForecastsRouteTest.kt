package app.kailua.feature.forecasts

import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import app.kailua.core.domain.forecast.CrossingForecast
import app.kailua.core.domain.forecast.ForecastImage
import app.kailua.core.domain.forecast.ForecastNote
import app.kailua.core.domain.forecast.ForecastSource
import app.kailua.core.domain.forecast.ForecastState
import app.kailua.core.domain.river.WindReading
import app.kailua.core.testing.FakeForecastRepository
import app.kailua.core.testing.FakeSettingsRepository
import app.kailua.core.ui.KailuaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h900dp")
class ForecastsRouteTest {

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val forecasts = FakeForecastRepository()
    private val settings = FakeSettingsRepository()
    private val night = mutableStateOf(false)

    /** Las 9 en Buenos Aires, el día del cruce. */
    private val now = Instant.parse("2027-01-03T12:00:00Z").toEpochMilli()
    private val midnight = now - 9 * HOUR

    private fun picture(name: String): File = folder.newFile(name).apply {
        outputStream().use { Bitmap.createBitmap(60, 40, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 80, it) }
    }

    private fun crossing() = CrossingForecast(
        id = "domingo",
        route = "San Isidro → Colonia",
        day = LocalDate.of(2027, 1, 3),
        reviewedMs = now - 20 * HOUR,
        sources = listOf(
            ForecastSource("Windguru Colonia", (3L..22L).map { WindReading(midnight + it * HOUR, 40.0 + it, 70.0 + it, 48.0) }),
            ForecastSource("Windy ECMWF", (0L..15L).map { WindReading(midnight + it * 3 * HOUR, 9.0, null, null) }),
        ),
        notes = listOf(ForecastNote("Canal Costanero", "09 h: través a babor, G1")),
        images = listOf(ForecastImage("a", "Windguru colonia", picture("a.jpg")), ForecastImage("b", "Windy ecmwf", null)),
    )

    private val older = CrossingForecast("viejo", "Colonia → San Isidro", LocalDate.of(2026, 11, 9), now - 60 * 24 * HOUR, emptyList(), emptyList(), emptyList())

    private fun show() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/Argentina/Buenos_Aires"))
        val viewModel = ForecastsViewModel(forecasts, settings) { now }
        compose.setContent {
            KailuaTheme(night.value) {
                ForecastsSync(viewModel)
                ForecastsRoute(viewModel)
            }
        }
    }

    private fun waitFor(text: String) = compose.waitUntil(text, 10_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun assertNone(text: String) = compose.onAllNodesWithText(text, substring = true).assertCountEquals(0)

    private fun withForecasts(vararg saved: CrossingForecast) {
        settings.settings.value = settings.settings.value.copy(forecastKey = KEY)
        forecasts.state.value = ForecastState(saved.toList(), updatedMs = now)
    }

    @Test
    fun `muestra el proximo cruce entero, y los otros para elegir`() {
        withForecasts(older, crossing())
        show()
        listOf("San Isidro → Colonia", "Domingo 3 de enero", "Revisado ayer 13:00, hace 20 h 00 min").forEach(::waitFor)
        // De Windguru, cada tres horas: lo de las 4 no está.
        listOf("Windguru Colonia", "43", "79", "Windy ECMWF", "Canal Costanero", "09 h: través a babor, G1").forEach(::waitFor)
        assertNone("44")
        waitFor("Todavía no se bajó.")
        waitFor("Falta bajar una captura.")
        assertEquals("recién bajado, no se vuelve a pedir", 0, forecasts.refreshes)
        assertEquals("lo guardado se trae una vez", 1, forecasts.loads)

        compose.onNodeWithText("Lunes 9 de noviembre · Colonia → San Isidro").performScrollTo().performClick()
        waitFor("Guardado en el equipo: se ve sin señal.")
        waitFor("Domingo 3 de enero · San Isidro → Colonia")
        assertNone("Canal Costanero")
        compose.onNodeWithText("Colonia → San Isidro").assertIsDisplayed()
    }

    @Test
    fun `una captura se agranda con un toque, tambien de noche`() {
        night.value = true
        withForecasts(crossing())
        show()
        compose.waitUntil("la captura", 10_000) { compose.onAllNodesWithContentDescription("Windguru colonia").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Windguru colonia").performScrollTo().performClick()
        compose.waitUntil("agrandada", 10_000) { compose.onAllNodesWithContentDescription("Cerrar").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil("las dos", 10_000) { compose.onAllNodesWithContentDescription("Windguru colonia").fetchSemanticsNodes().size == 2 }
        compose.onAllNodesWithContentDescription("Windguru colonia")[1].performTouchInput {
            pinch(center.copy(x = center.x - 10), center.copy(x = center.x - 100), center.copy(x = center.x + 10), center.copy(x = center.x + 100))
        }
        compose.onNodeWithContentDescription("Cerrar").performClick()
        compose.onAllNodesWithContentDescription("Cerrar").assertCountEquals(0)
    }

    @Test
    fun `la primera vez pide la clave, y no acepta cualquier cosa`() {
        show()
        compose.waitUntil("el pedido", 10_000) { compose.onAllNodesWithText("Guardar la clave").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Guardar la clave").assertIsNotEnabled()
        compose.onNodeWithText("Clave").performTextInput("k7m2q")
        compose.onNodeWithText("Guardar la clave").performClick()
        waitFor("No es una clave: son 20 letras y números.")
        compose.onNodeWithText("Clave").performTextInput("-9xw4t-0011a-bcdez")
        assertNone("No es una clave")
        val before = forecasts.refreshes
        compose.onNodeWithText("Guardar la clave").performClick()
        waitFor("Todavía no hay pronósticos")
        assertEquals(KEY, settings.settings.value.forecastKey)
        compose.waitUntil("los pide", 5_000) { forecasts.refreshes == before + 1 }
    }

    @Test
    fun `dice si no pudo bajar, y deja pedirlo de nuevo o cambiar la clave`() {
        withForecasts(crossing())
        forecasts.state.value = forecasts.state.value.copy(failed = true)
        show()
        waitFor("No se pudo actualizar")
        compose.onNodeWithText("Actualizar").performScrollTo().performClick()
        compose.waitUntil(5_000) { forecasts.refreshes == 1 }
        forecasts.state.value = forecasts.state.value.copy(refreshing = true)
        waitFor("Bajando…")
        assertNone("No se pudo actualizar")
        compose.onNodeWithText("Cambiar la clave").performScrollTo().performClick()
        waitFor("Hace falta la clave, una sola vez.")
    }

    @Test
    @Config(qualifiers = "w1000dp-h700dp")
    fun `en la tablet las capturas van al lado`() {
        withForecasts(crossing())
        show()
        waitFor("Canal Costanero")
        compose.onNodeWithText("Windguru colonia").assertIsDisplayed()
    }

    private companion object {
        const val HOUR = 3_600_000L
        const val KEY = "k7m2q9xw4t0011abcdez"
    }
}
