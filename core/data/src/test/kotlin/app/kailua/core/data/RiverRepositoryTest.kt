package app.kailua.core.data

import app.kailua.core.data.river.Internet
import app.kailua.core.data.river.SavedRiverRepository
import app.kailua.core.domain.river.RiverSource
import app.kailua.core.domain.river.TideStation
import app.kailua.core.domain.river.WaterLevel
import app.kailua.core.domain.river.WindReading
import app.kailua.core.domain.river.WindStation
import app.kailua.core.testing.FakeAppLog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.IOException
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList

/** Los archivos de `resources/rio` son respuestas de verdad, recortadas. La de Open-Meteo está armada según su documentación. */
@RunWith(RobolectricTestRunner::class)
class RiverRepositoryTest {

    private val now = Instant.parse("2026-12-30T16:00:00Z")
    private val log = FakeAppLog()
    private val asked = CopyOnWriteArrayList<String>()

    private fun saved(name: String) = javaClass.getResource("/rio/$name.json")!!.readText()

    private fun answer(address: String): String {
        asked += address
        return when {
            "observaciones" in address -> saved("altura")
            "corridas" in address -> saved("pronostico-altura")
            "metar" in address -> saved("viento")
            else -> List(4) { place ->
                """{"hourly":{"time":[1798646400,1798650000,1798653600],"wind_speed_10m":[${10 + place}.5,12,null],"wind_gusts_10m":[20,null,null],"wind_direction_10m":[180,190,null]}}"""
            }.toString()
        }
    }

    private fun repository(internet: Internet) = SavedRiverRepository(RuntimeEnvironment.getApplication(), internet, { now }, log)

    @Test
    fun `lee cada fuente como viene`() = runBlocking {
        val repository = repository(::answer)
        repository.refresh()
        val state = repository.state.value
        assertEquals(emptySet<RiverSource>(), state.failed)
        assertEquals(now.toEpochMilli(), state.updatedMs)
        assertEquals(WaterLevel(Instant.parse("2026-12-30T15:50:00Z").toEpochMilli(), 2.38), state.report.levels.getValue(TideStation.NORDEN).last())
        assertEquals("las tres que se miden", 3, state.report.levels.size)

        val forecast = state.report.levelForecast!!
        assertEquals(Instant.parse("2026-12-30T06:00:00Z").toEpochMilli(), forecast.issuedMs)
        assertEquals("solo la línea principal", listOf(1.24491, 1.38282), forecast.levels.map { it.meters })

        assertEquals("los que no se piden no van", setOf(WindStation.AEROPARQUE, WindStation.SAN_FERNANDO), state.report.wind.keys)
        assertEquals(WindReading(1_798_646_400_000, 13.0, 31.0, 160.0), state.report.wind[WindStation.AEROPARQUE])
        assertNull("sin racha informada", state.report.wind.getValue(WindStation.SAN_FERNANDO).gustKnots)

        val wind = state.report.windForecast.getValue(TideStation.BUENOS_AIRES)
        assertEquals(listOf(WindReading(1_798_646_400_000, 11.5, 20.0, 180.0), WindReading(1_798_650_000_000, 12.0, null, 190.0)), wind)

        assertTrue(asked.any { "series/52/observaciones?timestart=2026-12-29&timeend=2026-12-31" in it })
        assertTrue(asked.any { "ids=SABE,SADF,SUCA" in it })
        assertTrue(asked.all { it.startsWith("https://") })
    }

    @Test
    fun `sin internet queda lo ultimo, tambien al volver a abrir la app`() = runBlocking {
        repository(::answer).refresh()
        val offline = repository { throw IOException("sin internet") }
        offline.refresh()
        val state = offline.state.value
        assertEquals(RiverSource.entries.toSet(), state.failed)
        assertNull(state.updatedMs)
        assertEquals(3, state.report.levels.size)
        assertEquals(2, state.report.wind.size)
        assertTrue(log.entries.any { "No se pudo bajar el viento medido" in it })
    }

    @Test
    fun `lo guardado se lee sin internet, y una sola vez`() = runBlocking {
        repository(::answer).refresh()
        val reopened = repository { throw AssertionError("leer lo guardado no pide nada: $it") }
        assertTrue("hasta que se pide, nada", reopened.state.value.report.levels.isEmpty())
        reopened.load()
        val loaded = reopened.state.value
        assertEquals(3, loaded.report.levels.size)
        assertEquals(2, loaded.report.wind.size)
        assertNull("leerlo no es haberlo bajado", loaded.updatedMs)
        assertEquals(false, loaded.refreshing)
        reopened.load()
        assertSame("la segunda vez no toca nada", loaded, reopened.state.value)
    }

    @Test
    fun `si una no contesta o manda cualquier cosa, las otras siguen`() = runBlocking {
        val repository = repository { if ("open-meteo" in it) """{"error":true}""" else if ("corridas" in it) """{"forecast_date":"ayer"}""" else answer(it) }
        repository.refresh()
        assertEquals(setOf(RiverSource.WIND_FORECAST, RiverSource.LEVEL_FORECAST), repository.state.value.failed)
        assertEquals(3, repository.state.value.report.levels.size)
    }

    @Test
    fun `pedirlo dos veces a la vez baja una sola`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val repository = repository { gate.await(); answer(it) }
        val first = async { repository.refresh() }
        while (!repository.state.value.refreshing) kotlinx.coroutines.yield()
        repository.refresh()
        gate.complete(Unit)
        first.await()
        assertEquals(6, asked.size)
        assertEquals(false, repository.state.value.refreshing)
    }
}
