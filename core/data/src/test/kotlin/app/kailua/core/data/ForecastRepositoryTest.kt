package app.kailua.core.data

import app.kailua.core.data.forecast.ForecastServer
import app.kailua.core.data.forecast.SavedForecastRepository
import app.kailua.core.data.river.Internet
import app.kailua.core.domain.forecast.ForecastNote
import app.kailua.core.domain.river.WindReading
import app.kailua.core.testing.FakeAppLog
import app.kailua.core.testing.FakeSettingsRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList

/** `resources/pronosticos/lista.json` is what Firestore answers to what `tools/pronosticos/subir.py` uploads, trimmed. */
@RunWith(RobolectricTestRunner::class)
class ForecastRepositoryTest {

    private val now = Instant.parse("2027-01-03T12:00:00Z")
    private val log = FakeAppLog()
    private val settings = FakeSettingsRepository()
    private val asked = CopyOnWriteArrayList<String>()
    private val folder = File(RuntimeEnvironment.getApplication().filesDir, "pronosticos")
    private val list = javaClass.getResource("/pronosticos/lista.json")!!.readText()
    private val images = listOf("captura uno", "captura dos")

    @Before
    fun setUp() = runBlocking { settings.setForecastKey(KEY) }

    private fun imageAnswer(content: String) = """{"fields":{"jpg":{"bytesValue":"${Base64.getEncoder().encodeToString(content.toByteArray())}"}}}"""

    private fun answer(address: String): String {
        asked += address
        if ("/capturas/" !in address) return list
        val id = address.substringAfterLast('/')
        return imageAnswer(images.single { sha(it).startsWith(id) })
    }

    private fun sha(text: String) = java.security.MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun repository(internet: Internet) =
        SavedForecastRepository(RuntimeEnvironment.getApplication(), ForecastServer.firebase("barco"), internet, settings, { now }, log)

    private fun savedImages() = File(folder, "capturas").list().orEmpty().toSet()

    @Test
    fun `lee lo que se subio, con sus capturas`() = runBlocking {
        val repository = repository(::answer)
        repository.refresh()
        val state = repository.state.value
        assertEquals(emptyList<String>(), log.entries)
        assertFalse(state.failed)
        assertEquals(now.toEpochMilli(), state.updatedMs)
        val forecast = state.forecasts.single()
        assertEquals("2027-01-03-202701011230", forecast.id)
        assertEquals("San Isidro → Colonia", forecast.route)
        assertEquals(LocalDate.of(2027, 1, 3), forecast.day)
        assertEquals(Instant.parse("2027-01-01T15:30:00Z").toEpochMilli(), forecast.reviewedMs)
        assertEquals(listOf("Windguru Colonia", "Windy ECMWF, mitad del río"), forecast.sources.map { it.name })
        assertEquals(WindReading(Instant.parse("2027-01-03T06:00:00Z").toEpochMilli(), 12.0, 18.0, 48.0), forecast.sources[0].hours.first())
        assertEquals("sin racha ni dirección", WindReading(Instant.parse("2027-01-03T09:00:00Z").toEpochMilli(), 11.0, null, null), forecast.sources[1].hours.last())
        assertEquals(listOf(ForecastNote("Canal Costanero", "09 h: través a babor, G1\n12 h: casi nada, a motor")), forecast.notes)
        assertEquals(images, forecast.images.map { it.file!!.readText() })
        assertEquals(
            "https://firestore.googleapis.com/v1/projects/barco/databases/(default)/documents/barcos/$KEY/pronosticos?pageSize=10&orderBy=dia%20desc",
            asked.first(),
        )
        assertTrue(asked.drop(1).all { "/barcos/$KEY/pronosticos/2027-01-03-202701011230/capturas/" in it })
    }

    @Test
    fun `sin internet queda todo, tambien al volver a abrir la app, y las capturas no se bajan dos veces`() = runBlocking {
        repository(::answer).refresh()
        val offline = repository { throw IOException("sin internet") }
        offline.load()
        assertEquals(images, offline.state.value.forecasts.single().images.map { it.file!!.readText() })
        offline.refresh()
        assertTrue(offline.state.value.failed)
        assertNull(offline.state.value.updatedMs)
        assertEquals(0, offline.state.value.forecasts.single().missingImages)
        assertTrue(log.entries.any { "No se pudieron bajar los pronósticos" in it })
        asked.clear()
        repository(::answer).refresh()
        assertEquals("solo la lista", 1, asked.size)
    }

    @Test
    fun `si se corta a mitad de camino muestra lo que llego, y despues baja lo que falta`() = runBlocking {
        val cut = repository { if ("/capturas/" in it) throw IOException("se cortó") else answer(it) }
        cut.refresh()
        assertTrue(cut.state.value.failed)
        assertEquals(2, cut.state.value.forecasts.single().missingImages)
        assertEquals(2, cut.state.value.forecasts.single().sources.size)
        repository(::answer).run {
            refresh()
            assertFalse(state.value.failed)
            assertEquals(0, state.value.forecasts.single().missingImages)
        }
    }

    @Test
    fun `una captura que llega mal no se guarda, y las otras si`() = runBlocking {
        val repository = repository { address ->
            if (address.endsWith(sha(images[0]).take(20))) imageAnswer("otra cosa") else answer(address)
        }
        repository.refresh()
        assertTrue(repository.state.value.failed)
        assertEquals(listOf(null, images[1]), repository.state.value.forecasts.single().images.map { it.file?.readText() })
        assertEquals(setOf("${sha(images[1]).take(20)}.jpg"), savedImages())
        assertTrue(log.entries.any { "llegó mal" in it })
        val garbled = repository { """{"fields":{"jpg":{"bytesValue":"%%%"}}}""" }
        garbled.load()
        assertEquals("lo que ya estaba sigue", 1, savedImages().size)
    }

    @Test
    fun `una clave equivocada o una respuesta rara no borran lo guardado`() = runBlocking {
        repository(::answer).refresh()
        for (strange in listOf("{}", "no es json", """{"documents":[{"name":"x","fields":{"dia":{"stringValue":"ayer"}}}]}""")) {
            val repository = repository { strange }
            repository.refresh()
            assertEquals(strange, 1, repository.state.value.forecasts.size)
            assertEquals(strange, 2, savedImages().size)
        }
    }

    @Test
    fun `lo que ya no esta en la lista libera sus capturas`() = runBlocking {
        repository(::answer).refresh()
        assertEquals(2, savedImages().size)
        repository { list.replace(sha(images[0]).take(20), sha(images[1]).take(20)) }.refresh()
        assertEquals(setOf("${sha(images[1]).take(20)}.jpg"), savedImages())
    }

    @Test
    fun `sin clave no pide nada, y dos pedidos a la vez son uno`() = runBlocking {
        settings.settings.value = settings.settings.value.copy(forecastKey = null)
        repository { throw AssertionError("sin clave no hay qué pedir: $it") }.run {
            refresh()
            assertFalse(state.value.failed)
            assertFalse(state.value.refreshing)
        }
        settings.setForecastKey(KEY)
        val gate = CompletableDeferred<Unit>()
        val repository = repository { gate.await(); answer(it) }
        val first = async { repository.refresh() }
        while (!repository.state.value.refreshing) yield()
        repository.refresh()
        gate.complete(Unit)
        first.await()
        assertEquals("la lista y sus dos capturas", 3, asked.size)
    }

    private companion object {
        const val KEY = "k7m2q9xw4t0011abcdez"
    }
}
