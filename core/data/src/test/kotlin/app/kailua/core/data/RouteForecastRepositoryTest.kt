package app.kailua.core.data

import androidx.room.Room
import app.kailua.core.data.river.Internet
import app.kailua.core.data.routes.RouteForecastRow
import app.kailua.core.data.routes.SavedRouteForecastRepository
import app.kailua.core.data.trips.TripDatabase
import app.kailua.core.domain.routes.CurrentReading
import app.kailua.core.domain.routes.Route
import app.kailua.core.domain.routes.RouteForecastState
import app.kailua.core.domain.routes.RoutePoint
import app.kailua.core.nmea.GeoPoint
import app.kailua.core.testing.FakeAppLog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.IOException
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList

/** `resources/derrotas/viento.json` es una respuesta de verdad, recortada. Las otras son iguales, con los huecos que puede traer. */
@RunWith(RobolectricTestRunner::class)
class RouteForecastRepositoryTest {

    private val app = RuntimeEnvironment.getApplication()
    private val database = Room.databaseBuilder(app, TripDatabase::class.java, TripDatabase.NAME).allowMainThreadQueries().build()
    private val log = FakeAppLog()
    private val asked = CopyOnWriteArrayList<String>()
    private val now = Instant.parse("2026-12-30T16:00:00Z")
    private val points = listOf(RoutePoint(GeoPoint(-34.4812, -57.8634)), RoutePoint(GeoPoint(-34.5, -57.73)))
    private val route = runBlocking { Route(database.routes().insert("Colonia – Riachuelo", points), "Colonia – Riachuelo", points) }

    @After
    fun tearDown() {
        database.close()
        app.deleteDatabase(TripDatabase.NAME)
    }

    private fun place(east: Int) = """{"latitude":-34.5,"hourly":{"time":[1798646400,1798650000,1798653600],
        "wind_speed_10m_ecmwf_ifs":[${10 + east},12,null],"wind_gusts_10m_ecmwf_ifs":[14,null,null],"wind_direction_10m_ecmwf_ifs":[180,190,null],
        "wind_speed_10m_gfs_seamless":[${12 + east},20,null],"wind_gusts_10m_gfs_seamless":[18,30,null],"wind_direction_10m_gfs_seamless":[200,190,null],
        "wind_speed_10m_icon_seamless":[null,null,null],"wind_gusts_10m_icon_seamless":[null,null,null],"wind_direction_10m_icon_seamless":[null,null,null]}}"""

    private val good = "[${place(0)},${place(1)},${place(2)}]"

    /** Una respuesta de verdad, recortada: en el tercer lugar contesta con un punto más lejos. */
    private val currents = """[
        {"latitude":-34.5,"longitude":-57.83333,"hourly":{"time":[1798646400,1798650000,1798653600],"ocean_current_velocity":[1.3,1.0,null],"ocean_current_direction":[293,292,null]}},
        {"latitude":-34.5,"longitude":-57.83333,"hourly":{"time":[1798646400],"ocean_current_velocity":[0.7],"ocean_current_direction":[117]}},
        {"latitude":-34.416664,"longitude":-57.5,"hourly":{"time":[1798646400],"ocean_current_velocity":[0.1],"ocean_current_direction":[315]}}]"""

    /** @param wind lo que contesta el pronóstico de viento. @param current lo de la corriente, o null si no contesta. */
    private fun repository(wind: String, current: String?) = repository {
        asked += it
        if ("marine-api" in it) current ?: throw IOException("sin corriente") else wind
    }

    private fun repository(internet: Internet) = SavedRouteForecastRepository(database.routes(), internet, { now }, log)

    private suspend fun SavedRouteForecastRepository.state(): RouteForecastState = forecast(route.id).first()

    @Test
    fun `lee una respuesta de verdad`() = runBlocking {
        val repository = repository(javaClass.getResource("/derrotas/viento.json")!!.readText(), null)
        repository.refresh(route)
        val hours = repository.state().forecast!!.places.first().hours
        assertEquals(3, hours.size)
        assertEquals(1798675200000L, hours[0].atMs)
        assertEquals(18.033, hours[0].knots, 0.01)
        assertEquals(26.2, hours[0].gustKnots!!, 0.0)
        assertTrue("en el agua, no en la costa de enfrente", "cell_selection=sea" in asked.first())
    }

    @Test
    fun `junta los modelos en cada lugar de la derrota`() = runBlocking {
        val repository = repository(good, currents)
        assertEquals(RouteForecastState(), repository.state())
        repository.refresh(route)
        val forecast = repository.state().forecast!!
        assertEquals(now.toEpochMilli(), forecast.downloadedMs)
        assertEquals("redondeadas: no hace falta contar más", listOf(-57.86, -57.8, -57.73), forecast.places.map { it.position.longitude })
        val hours = forecast.places[1].hours
        assertEquals("la hora sin ningún modelo no está", 2, hours.size)
        assertEquals(12.0, hours[0].knots, 0.0)
        assertEquals(18.0, hours[0].gustKnots!!, 0.0)
        assertEquals(190.0, hours[0].fromDeg!!, 0.01)
        assertTrue(hours[1].isDisputed)
        assertEquals(1_798_646_400_000, hours[0].atMs)
        val address = asked.first()
        assertTrue(address, address.startsWith("https://api.open-meteo.com/v1/forecast?latitude=-34.48,-34.49,-34.5&longitude=-57.86,-57.8,-57.73&"))
        assertEquals(listOf(CurrentReading(1_798_646_400_000, 1.3, 293.0), CurrentReading(1_798_650_000_000, 1.0, 292.0)), forecast.currents[0].hours)
        assertEquals(GeoPoint(-34.416664, -57.5), forecast.currents[2].grid)
        assertEquals(listOf(true, true, false), forecast.currents.map { it.isUsable })
        assertTrue(asked[1].startsWith("https://marine-api.open-meteo.com/v1/marine?latitude=-34.48,-34.49,-34.5&"))
        assertTrue("models=ecmwf_ifs,gfs_seamless,icon_seamless" in address)
    }

    @Test
    fun `sin internet, o con una respuesta rara, queda la buena que habia`() = runBlocking {
        repository { good }.refresh(route)
        val bad = listOf(
            """{"error":true,"reason":"Daily API request limit exceeded."}""",
            "[${place(0)}]",
            "[{},{},{}]",
            "[${place(0)},${place(0)},{\"hourly\":{\"time\":[1798646400],\"wind_speed_10m\":[12]}}]",
        )
        for (answer in bad) {
            val repository = repository { answer }
            repository.refresh(route)
            assertTrue(answer, repository.state().failed)
            assertEquals(answer, 3, repository.state().forecast!!.places.size)
        }
        var online = false
        val repository = repository { if (online) good else throw IOException("sin internet") }
        repository.refresh(route)
        assertTrue(repository.state().failed)
        assertTrue(log.entries.any { "sin internet" in it })
        online = true
        repository.refresh(route)
        assertEquals(false, repository.state().failed)
    }

    @Test
    fun `sin la corriente el viento sirve igual, y queda la corriente que habia`() = runBlocking {
        for (bad in listOf(null, """{"error":true}""", "[]", "[{},{},{}]")) {
            val repository = repository(good, bad)
            repository.refresh(route)
            assertEquals(false, repository.state().failed)
            assertEquals(3, repository.state().forecast!!.places.size)
            assertEquals(0, repository.state().forecast!!.currents.size)
        }
        repository(good, currents).refresh(route)
        val repository = repository(good, null)
        repository.refresh(route)
        assertEquals(3, repository.state().forecast!!.currents.size)
        assertTrue(log.entries.any { "corriente" in it })
    }

    @Test
    fun `se borra con la derrota, aunque se este bajando`() = runBlocking {
        repository { good }.refresh(route)
        database.routes().delete(route.id)
        val repository = repository { good }
        assertNull(repository.state().forecast)
        repository.refresh(route)
        assertTrue(repository.state().failed)
        assertNull(repository.state().forecast)
    }

    @Test
    fun `pedirlo dos veces a la vez baja una sola, y uno guardado que no se entiende no rompe nada`() = runBlocking {
        database.routes().save(RouteForecastRow(route.id, 1, "[]", "cualquier cosa"))
        val gate = CompletableDeferred<Unit>()
        val repository = repository { asked += it; gate.await(); good }
        assertNull(repository.state().forecast)
        val first = async { repository.refresh(route) }
        while (!repository.state().refreshing) kotlinx.coroutines.yield()
        repository.refresh(route)
        gate.complete(Unit)
        first.await()
        assertEquals("el viento y la corriente, una vez", 2, asked.size)
        assertEquals(false, repository.state().refreshing)
    }
}
