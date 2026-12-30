package app.kailua.feature.routes

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.RawLine
import app.kailua.core.domain.SourceEvent
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.routes.CurrentReading
import app.kailua.core.domain.routes.ForecastWind
import app.kailua.core.domain.routes.PlaceCurrent
import app.kailua.core.domain.routes.ImportProblem
import app.kailua.core.domain.routes.ImportResult
import app.kailua.core.domain.routes.PlaceForecast
import app.kailua.core.domain.routes.Route
import app.kailua.core.domain.routes.RouteForecast
import app.kailua.core.domain.routes.RouteForecastState
import app.kailua.core.domain.routes.RoutePoint
import app.kailua.core.domain.routes.RouteWatch
import app.kailua.core.domain.routes.StartRoute
import app.kailua.core.domain.routes.forecastPlaces
import app.kailua.core.domain.trips.CurrentTrip
import app.kailua.core.domain.trips.Sample
import app.kailua.core.domain.trips.Trip
import app.kailua.core.domain.trips.TripGuide
import app.kailua.core.nmea.GeoPoint
import app.kailua.core.testing.FIX
import app.kailua.core.testing.FakeAppLog
import app.kailua.core.testing.WIND
import app.kailua.core.testing.FakeBoatRepository
import app.kailua.core.testing.FakeRiverRepository
import app.kailua.core.testing.FakeRouteForecastRepository
import app.kailua.core.testing.FakeRouteRepository
import app.kailua.core.testing.FakeSettingsRepository
import app.kailua.core.testing.FakeTripRepository
import app.kailua.core.ui.KailuaTheme
import app.kailua.core.ui.clockText
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant

private const val HOUR_MS = 3_600_000L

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
        val viewModel = viewModel()
        compose.setContent { KailuaTheme(night) { RoutesRoute(viewModel) } }
        return viewModel
    }

    private val boat = FakeBoatRepository()
    private val settings = FakeSettingsRepository()
    private val forecasts = FakeRouteForecastRepository()
    private val river = FakeRiverRepository()
    private val nowMs = 1_798_642_800_000L // en punto
    private val watch = RouteWatch(routes, forecasts, river, trips, settings, FakeAppLog()) { nowMs }

    private fun viewModel() =
        RoutesViewModel(routes, StartRoute(trips, TripGuide(boat, trips, FakeAppLog()), routes), trips, forecasts, river, watch, settings, boat) { nowMs }

    /** A Juan Lacaze se va al este: primero viene del sur, y después se cierra. */
    private fun forecast(downloadedMs: Long = nowMs) = RouteForecast(
        downloadedMs,
        lacaze.forecastPlaces().map { place ->
            PlaceForecast(place, List(48) { hour ->
                if (hour < 2) ForecastWind(nowMs + hour * HOUR_MS, 10.0, 13.0, 170.0) else ForecastWind(nowMs + hour * HOUR_MS, 16.0, null, 100.0, 11.0, 19.0)
            })
        },
        // Tres horas a favor, y después en contra.
        lacaze.forecastPlaces().map { place ->
            PlaceCurrent(place, place, List(48) { hour -> CurrentReading(nowMs + hour * HOUR_MS, 0.5, if (hour < 3) 85.0 else 265.0) })
        },
    )

    private fun hourText(hours: Int) = clockText(nowMs + hours * HOUR_MS, nowMs)

    private fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()

    @Test
    fun `antes de salir se prueba a que hora conviene, y se arranca desde ahi`() {
        routes.routes.value = listOf(lacaze)
        forecasts.next = forecast()
        start()
        compose.onNodeWithTag("derrotas").performScrollToNode(hasText("Ver el viento que viene"))
        compose.onNodeWithText("Ver el viento que viene").performClick()
        waitForText("Actualizar")
        waitForText("A las ${hourText(2)} se te cierra el viento")
        waitForText("hay que hacer bordos")
        waitForText("11 a 19 kn, según el modelo")
        waitForText("racha 13")
        waitForText("0,5 kn a favor")
        waitForText("cambiando en contra")
        waitForText("la corriente ya va en contra")
        waitForText("una hora y media")
        compose.onNodeWithContentDescription("Si salís: más").performScrollTo().performClick()
        compose.waitUntil("una hora después", 5_000) {
            compose.onAllNodes(hasContentDescription("Si salís: menos") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Si salís: menos").performClick()
        waitForText("Ahora")
        compose.onNodeWithContentDescription("Velocidad, a mano: más").performClick()
        waitForText("5,5 kn")
        assertEquals(5.5, settings.settings.value.routeKnots, 0.0)
        tap("Actualizar")
        compose.waitUntil("pedido", 5_000) { forecasts.asked.size == 2 }
        tap("Arrancar ahora")
        compose.waitUntil("siguiéndola", 5_000) { routes.following.value == lacaze }
        compose.onNodeWithContentDescription("Volver a las derrotas").performScrollTo().performClick()
        waitForText("Cargar un GPX")
    }

    @Test
    fun `navegandola, la tira dice lo proximo, y abierta compara con lo que se mide`() {
        routes.routes.value = listOf(lacaze)
        forecasts.next = forecast()
        routes.following.value = lacaze
        trips.current.value = CurrentTrip(Trip(1, nowMs, null, DataSource.LIVE), last = Sample(nowMs, lacaze.points.first().position, 5.0))
        boat.session.value = listOf(WIND, FIX).fold(BoatSession()) { session, line -> session.on(SourceEvent.Line(line), 1_000, RawLine(Instant.EPOCH, line)) }
        val viewModel = viewModel()
        var opened = 0
        val scope = MainScope()
        scope.launch { watch.run() }
        compose.setContent {
            KailuaTheme(night = false) {
                Column {
                    RouteStripRoute(onOpen = { opened++ }, viewModel)
                    RoutesRoute(viewModel)
                }
            }
        }
        waitForText("A las ${hourText(2)} se te cierra el viento")
        waitForText("Llegás")
        compose.onNodeWithContentDescription("Ver lo que viene").performClick()
        assertEquals(1, opened)
        waitForText("9,2 kn")
        waitForText("Como decía el pronóstico")
        waitForText("puestos a mano hasta tener diez minutos")
        tap("Dejar de seguirla")
        compose.waitUntil("sin tira", 5_000) { compose.onAllNodesWithContentDescription("Ver lo que viene").fetchSemanticsNodes().isEmpty() }
        waitForText("Arrancar ahora")
        scope.cancel()
    }

    @Test
    fun `sin internet dice de cuando es lo que muestra`() {
        routes.routes.value = listOf(lacaze)
        val viewModel = start()
        viewModel.open(1)
        waitForText("Sin pronóstico")
        waitForText("No hay internet")
        waitForText("Sin pronóstico de viento para esta hora")
        forecasts.states.value = mapOf(1L to RouteForecastState(forecast(nowMs - 7 * HOUR_MS), failed = true))
        waitForText("Pronóstico de hace 7 h 00 min")
        viewModel.close()
        waitForText("Cargar un GPX")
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
