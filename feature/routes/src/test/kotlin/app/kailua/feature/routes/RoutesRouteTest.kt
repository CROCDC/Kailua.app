package app.kailua.feature.routes

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.routes.ImportProblem
import app.kailua.core.domain.routes.ImportResult
import app.kailua.core.domain.routes.Route
import app.kailua.core.domain.routes.RoutePoint
import app.kailua.core.domain.routes.StartRoute
import app.kailua.core.domain.trips.CurrentTrip
import app.kailua.core.domain.trips.Trip
import app.kailua.core.domain.trips.TripGuide
import app.kailua.core.nmea.GeoPoint
import app.kailua.core.testing.FakeAppLog
import app.kailua.core.testing.FakeBoatRepository
import app.kailua.core.testing.FakeRouteRepository
import app.kailua.core.testing.FakeTripRepository
import app.kailua.core.ui.KailuaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h800dp")
class RoutesRouteTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val trips = FakeTripRepository()
    private val routes = FakeRouteRepository()

    private fun route(id: Long, name: String, east: Double = -57.44) =
        Route(id, name, listOf(GeoPoint(-34.48, -57.86), GeoPoint(-34.50, -57.73), GeoPoint(-34.45, east)).map(::RoutePoint))

    private val lacaze = route(1, "Colonia – Juan Lacaze")

    private fun start(night: Boolean = false): RoutesViewModel {
        val viewModel = RoutesViewModel(routes, StartRoute(trips, TripGuide(FakeBoatRepository(), trips, FakeAppLog()), routes), trips)
        compose.setContent { KailuaTheme(night) { RoutesRoute(viewModel) } }
        return viewModel
    }

    private fun scrollTo(text: String) = compose.onNodeWithTag("derrotas").performScrollToNode(hasText(text, substring = true))

    private fun waitForText(text: String) = compose.waitUntil(text, 5_000) {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun `un GPX se elige entre los archivos y queda en la lista`() {
        start()
        scrollTo("no avisa de bajos")
        routes.next = ImportResult.Loaded(listOf(lacaze))
        compose.onNodeWithText("Cargar un GPX").performClick()
        val asked = shadowOf(compose.activity).nextStartedActivityForResult
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, asked.intent.action)
        compose.runOnUiThread {
            shadowOf(compose.activity).receiveResult(asked.intent, Activity.RESULT_OK, Intent().setData(Uri.parse("content://otra/1")))
        }
        waitForText("Cargada: Colonia – Juan Lacaze")
        assertEquals(listOf("content://otra/1"), routes.imported)
        scrollTo("3 puntos · 21,2 mn")
    }

    @Test
    fun `arrancarla empieza la salida y pasa primera, y se puede dejar`() {
        routes.routes.value = listOf(route(2, "Otra", -57.5), lacaze)
        start()
        compose.onNodeWithTag("derrotas").performScrollToNode(hasText("Colonia – Juan Lacaze"))
        compose.onAllNodesWithText("Arrancar con la salida").let { it[it.fetchSemanticsNodes().lastIndex] }.performClick()
        compose.waitUntil("siguiéndola", 5_000) { routes.following.value == lacaze }
        assertEquals(listOf("empezar"), trips.calls)
        trips.current.value = CurrentTrip(Trip(1, 0, null, DataSource.LIVE))
        scrollTo("En marcha")
        scrollTo("Dejar de seguirla")
        compose.onNodeWithText("Dejar de seguirla").performClick()
        compose.waitUntil("sin seguir", 5_000) { routes.following.value == null }
        // La salida sigue: arrancar otra no empieza otra salida.
        waitForText("Seguir esta derrota")
    }

    @Test
    fun `borrar pregunta antes`() {
        routes.routes.value = listOf(lacaze)
        start(night = true)
        val trash = "Borrar Colonia – Juan Lacaze"
        compose.onNodeWithContentDescription(trash).performClick()
        compose.onNodeWithText("Cancelar").performClick()
        assertEquals(1, routes.routes.value.size)
        compose.onNodeWithContentDescription(trash).performClick()
        compose.onNodeWithText("Borrarla").performClick()
        compose.waitUntil("borrada", 5_000) { routes.routes.value.isEmpty() }
    }

    @Test
    fun `lo que no se pudo cargar dice que hacer`() {
        val viewModel = start()
        assertNull(viewModel.notice.value)
        fun load(result: ImportResult, shown: String) {
            routes.next = result
            viewModel.import("content://otra/1")
            waitForText(shown)
        }
        load(ImportResult.Failed(ImportProblem.UNREADABLE), "Tiene que ser un GPX")
        load(ImportResult.Failed(ImportProblem.NO_ROUTE), "puntos sueltos")
        load(ImportResult.Failed(ImportProblem.BAD_POINT), "No se cargó nada")
        load(ImportResult.Loaded(emptyList(), listOf(lacaze)), "Ya la tenías: Colonia – Juan Lacaze")
        load(ImportResult.Loaded(listOf(lacaze, route(2, "Vuelta"))), "Cargadas 2: Colonia – Juan Lacaze, Vuelta")
    }
}
