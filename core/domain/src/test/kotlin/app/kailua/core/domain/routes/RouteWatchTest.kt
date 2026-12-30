package app.kailua.core.domain.routes

import app.kailua.core.domain.DataSource
import app.kailua.core.domain.trips.CurrentTrip
import app.kailua.core.domain.trips.Sample
import app.kailua.core.domain.trips.Trip
import app.kailua.core.domain.trips.TripRecord
import app.kailua.core.nmea.GeoPoint
import app.kailua.core.testing.FakeAppLog
import app.kailua.core.testing.FakeRiverRepository
import app.kailua.core.testing.FakeRouteForecastRepository
import app.kailua.core.testing.FakeRouteRepository
import app.kailua.core.testing.FakeSettingsRepository
import app.kailua.core.testing.FakeTripRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RouteWatchTest {

    private val start = 1_798_642_800_000L
    private val route = Route(1, "prueba", listOf(GeoPoint(-34.5, -57.9), GeoPoint(-34.5, -57.5)).map(::RoutePoint))
    private val routes = FakeRouteRepository().apply { routes.value = listOf(route) }
    private val forecasts = FakeRouteForecastRepository()
    private val trips = FakeTripRepository()
    private val settings = FakeSettingsRepository()
    private val log = FakeAppLog()

    private fun TestScope.watch() = RouteWatch(routes, forecasts, FakeRiverRepository(), trips, settings, log) { start + currentTime }

    private fun forecast(downloadedMs: Long) =
        RouteForecast(downloadedMs, listOf(PlaceForecast(GeoPoint(-34.5, -57.9), List(12) { ForecastWind(start + it * 3_600_000L, 12.0, 15.0, 180.0) })))

    private fun sample(minute: Int, knots: Double) = Sample(start + minute * 60_000L, route.place(minute * knots / 60).position, knots)

    private fun sailed(minute: Int, knots: Double, id: Long = 7) {
        trips.current.value = CurrentTrip(Trip(id, start, null, DataSource.LIVE), last = sample(minute, knots))
    }

    @Test
    fun `usa la velocidad a mano hasta saber a cuanto se avanza`() = runTest {
        forecasts.next = forecast(start)
        val watch = watch()
        val running = launch { watch.run() }
        runCurrent()
        assertNull("sin derrota en marcha", watch.following.value)

        routes.follow(1)
        sailed(0, 6.0)
        runCurrent()
        watch.following.value!!.let {
            assertEquals(SpeedBasis.BY_HAND, it.basis)
            assertEquals(5.0, it.knots, 0.0)
            assertEquals(12.0, it.outlook.ahead.first().wind!!.knots, 0.0)
        }
        settings.setRouteKnots(4.0)
        runCurrent()
        assertEquals(4.0, watch.following.value!!.knots, 0.0)

        for (minute in 1..40) {
            sailed(minute, 6.0)
            runCurrent()
        }
        watch.following.value!!.let {
            assertEquals(SpeedBasis.MADE_GOOD, it.basis)
            assertEquals(6.0, it.knots, 0.05)
            assertEquals(4.0, it.doneMiles, 0.05)
        }
        val before = watch.following.value
        trips.current.value = trips.current.value!!.let { it.copy(last = it.last!!.copy(atMs = it.last!!.atMs + 1_000)) }
        runCurrent()
        assertTrue("un segundo después no hay nada que recalcular", before === watch.following.value)

        routes.stopFollowing()
        runCurrent()
        assertNull(watch.following.value)
        running.cancel()
    }

    @Test
    fun `si la app se cerro, retoma con lo ya navegado`() = runTest {
        trips.records[7] = TripRecord(Trip(7, start, null, DataSource.LIVE), (0..30).map { sample(it, 6.0) } + Sample(start + 1_810_000), emptyList())
        val watch = watch()
        val running = launch { watch.run() }
        routes.follow(1)
        sailed(31, 6.0)
        runCurrent()
        assertEquals(3.1, watch.following.value!!.doneMiles, 0.05)
        assertEquals(SpeedBasis.MADE_GOOD, watch.following.value!!.basis)

        trips.current.value = null
        runCurrent()
        assertNotNull(watch.following.value)
        running.cancel()
        runCurrent()
        assertNull("sin conexión no se sigue nada", watch.following.value)
    }

    @Test
    fun `quieto no es una velocidad, y un salto tampoco`() {
        var still = RouteProgress()
        for (minute in 0..20) still = still.on(route, start + minute * 60_000L, sample(0, 0.0))
        assertNull(still.madeGoodKnots)

        var jumped = RouteProgress()
        for (minute in 0..12) jumped = jumped.on(route, start + minute * 60_000L, Sample(0, route.place(if (minute < 6) 0.0 else 10.0).position))
        assertEquals(10.0, jumped.doneMiles, 0.1)
        assertNull(jumped.madeGoodKnots)
        assertTrue(jumped === jumped.on(route, start + 99 * 60_000L, Sample(0)))
        assertNull(RouteProgress().madeGoodKnots)
    }

    @Test
    fun `baja el pronostico cada media hora, y sin internet insiste cada cinco minutos`() = runTest {
        val watch = watch()
        val running = launch { watch.run() }
        routes.follow(1)
        runCurrent()
        assertEquals(1, forecasts.asked.size)
        advanceTimeBy(5 * 60_000L + 1)
        assertEquals(2, forecasts.asked.size)
        forecasts.next = forecast(start + 10 * 60_000L)
        advanceTimeBy(5 * 60_000L)
        assertEquals(3, forecasts.asked.size)
        advanceTimeBy(25 * 60_000L)
        assertEquals("fresco: no se pide", 3, forecasts.asked.size)
        advanceTimeBy(5 * 60_000L)
        assertEquals(4, forecasts.asked.size)
        running.cancel()
    }

    @Test
    fun `si algo falla se anota y sigue, sin llevarse puesta la grabacion`() = runTest {
        var broken = true
        val failing = object : RouteForecastRepository by forecasts {
            override suspend fun refresh(route: Route) {
                check(!broken) { "falla pedida" }
                forecasts.refresh(route)
            }
        }
        val watch = RouteWatch(routes, failing, FakeRiverRepository(), trips, settings, log) { start + currentTime }
        val running = launch { watch.run() }
        routes.follow(1)
        sailed(0, 6.0)
        runCurrent()
        assertTrue(log.entries.single().contains("falla pedida"))
        assertNull(watch.following.value)
        broken = false
        advanceTimeBy(60_001)
        assertNotNull(watch.following.value)
        assertEquals(1, forecasts.asked.size)
        running.cancel()
    }
}
