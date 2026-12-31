package app.kailua.feature.river

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.kailua.core.domain.river.LevelForecast
import app.kailua.core.domain.river.RiverReport
import app.kailua.core.domain.river.RiverSource
import app.kailua.core.domain.river.RiverState
import app.kailua.core.domain.river.TideStation
import app.kailua.core.domain.river.WaterLevel
import app.kailua.core.domain.river.WindReading
import app.kailua.core.domain.river.WindStation
import app.kailua.core.testing.FakeRiverRepository
import app.kailua.core.testing.FakeSettingsRepository
import app.kailua.core.ui.KailuaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h900dp")
class RiverRouteTest {

    @get:Rule
    val compose = createComposeRule()

    private val river = FakeRiverRepository()
    private val settings = FakeSettingsRepository()
    private val widget = FakeHomeWidget()
    private val now = Instant.parse("2026-12-30T16:00:00Z").toEpochMilli()
    private val opened = mutableListOf<String>()

    private val stormy = RiverReport(
        levels = mapOf(TideStation.SAN_FERNANDO to listOf(WaterLevel(now - 70 * MINUTE, 2.25), WaterLevel(now - 10 * MINUTE, 2.38))),
        levelForecast = LevelForecast(
            now - 10 * HOUR,
            (-24L..90L).map { WaterLevel(now + it * HOUR, if (it <= 9) 1.8 + (it.coerceAtLeast(-5) + 5) * 0.12 else (3.5 - (it - 9) * 0.2).coerceAtLeast(0.6)) },
        ),
        wind = mapOf(
            WindStation.SAN_FERNANDO to WindReading(now - 5 * MINUTE, 20.0, 32.0, 200.0),
            WindStation.COLONIA to WindReading(now - 5 * MINUTE, 4.0, null, null),
            WindStation.AEROPARQUE to WindReading(now - 4 * HOUR, 13.0, 31.0, 160.0),
        ),
        windForecast = mapOf(TideStation.SAN_FERNANDO to (0L..40L).map { WindReading(now + it * HOUR, 15.0 + it, 30.0, 140.0) }),
    )

    private fun show() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/Argentina/Buenos_Aires"))
        val viewModel = RiverViewModel(river, settings, widget) { now }
        compose.setContent {
            CompositionLocalProvider(LocalUriHandler provides object : UriHandler { override fun openUri(uri: String) { opened += uri } }) {
                KailuaTheme(night = false) { RiverRoute(viewModel) }
            }
        }
        waitFor("Agua")
    }

    private fun waitFor(text: String) = compose.waitUntil(text, 10_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun assertNone(text: String) = compose.onAllNodesWithText(text, substring = true).assertCountEquals(0)

    @Test
    fun `de cada cosa dice cuanto hay y que hace, y lo que viene va en una tabla`() {
        river.state.value = RiverState(stormy, updatedMs = now)
        show()
        listOf("2,4", "Sube 12 cm por hora", "Medido hace 10 min. Con el pronóstico del INA.").forEach(::waitFor)
        waitFor("Crecida: 3,0 m a las 18:06")
        // La tabla de mareas: qué es, cuándo y, de la primera, cuánto falta; la altura y lo que puede errar.
        listOf("Pleamar", "22:00", "en 9 h 00 min", "3,5", "±0,5").forEach(::waitFor)
        waitFor("Del S, 200° · racha 32")
        waitFor("Aeropuerto de San Fernando, hace 5 min.")
        // La del viento: cada fila dice qué es, y el día va sobre su primera hora.
        listOf("viento", "racha", "hoy", "mañana", "14 h", "17 h", "5 h").forEach(::waitFor)
        assertNone("8 h")
        assertNone("No se pudo bajar")
        assertNone("Agregar el widget")
        assertEquals("recién bajado, no se vuelve a pedir", 0, river.refreshes)
    }

    @Test
    fun `sin internet queda la luna, y lo dice`() {
        river.state.value = RiverState(failed = setOf(RiverSource.WIND, RiverSource.LEVELS))
        show()
        waitFor("Sin mediciones: es solo la luna")
        waitFor("Sin medición de estas horas")
        waitFor("Aeropuerto de San Fernando.")
        assertNone("kn")
        assertNone("racha")
        waitFor("No se pudo bajar la altura del río ni el viento medido.")
        assertEquals("al abrirla pide", 1, river.refreshes)
        river.state.value = RiverState(failed = RiverSource.entries.toSet())
        waitFor("Sin internet: es lo último que se bajó.")
        compose.onNodeWithText("Actualizar").performScrollTo().performClick()
        compose.waitUntil(5_000) { river.refreshes == 2 }
        compose.onNodeWithText("Avisos del SHN").performScrollTo().performClick()
        assertEquals(listOf("https://www.hidro.gov.ar/oceanografia/pronostico.asp"), opened)
    }

    @Test
    fun `cada lugar trae su agua y su viento, y queda elegido`() {
        river.state.value = RiverState(stormy, updatedMs = now)
        show()
        compose.onNodeWithText("Colonia").performClick()
        waitFor("Calculado con el Pilote Norden: acá nadie mide.")
        waitFor("Aeropuerto de Colonia, hace 5 min.")
        waitFor("Variable")
        waitFor("el cero de la CARP en Colonia")
        assertNone("Crecida")
        assertEquals(TideStation.COLONIA, settings.settings.value.tideStation)
        compose.onNodeWithText("Colonia").assertIsSelected()
    }

    @Test
    fun `el widget se ofrece hasta que se agrega`() {
        widget.canAdd.value = true
        river.state.value = RiverState(stormy, updatedMs = now)
        show()
        compose.onNodeWithText("Agregar el widget a la pantalla de inicio").performScrollTo().performClick()
        compose.waitUntil(5_000) { widget.added == 1 }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Agregar el widget", substring = true).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    @Config(qualifiers = "w1000dp-h700dp")
    fun `en la tablet van los dos al lado`() {
        river.state.value = RiverState(stormy, refreshing = true, failed = setOf(RiverSource.WIND))
        show()
        waitFor("Bajando…")
        waitFor("Viento")
        assertNone("No se pudo bajar")
    }

    private companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
    }
}
