package app.kailua.feature.trips

import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.trips.Engine
import app.kailua.core.domain.trips.CurrentTrip
import app.kailua.core.domain.trips.Mainsail
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.trips.Sample
import app.kailua.core.domain.trips.Trip
import app.kailua.core.domain.trips.TripAdvice
import app.kailua.core.domain.trips.TripEvent
import app.kailua.core.domain.trips.TripGuide
import app.kailua.core.domain.trips.TripRecord
import app.kailua.core.domain.trips.TripSummary
import app.kailua.core.nmea.GeoPoint
import app.kailua.core.testing.FakeAppLog
import app.kailua.core.testing.FakeBoatRepository
import app.kailua.core.testing.FakeSettingsRepository
import app.kailua.core.testing.FakeTripRepository
import app.kailua.core.ui.KailuaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h2000dp")
class TripsRouteTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val boat = FakeBoatRepository()
    private val settings = FakeSettingsRepository()
    private val trips = FakeTripRepository()
    private val guide = TripGuide(boat, trips, FakeAppLog())
    private val nowMs = System.currentTimeMillis()

    private fun start() {
        val viewModel = TripsViewModel(boat, settings, trips, guide)
        compose.setContent { KailuaTheme(night = false) { TripsRoute(viewModel) } }
    }

    /** Lo de la salida que va al pie de los instrumentos. */
    private fun startControls(roomy: Boolean = true) {
        val viewModel = TripsViewModel(boat, settings, trips, guide)
        compose.setContent { KailuaTheme(night = false) { Scrolling { TripControlsRoute(roomy, viewModel = viewModel) } } }
    }

    /** Como en la pantalla de los instrumentos, pero con lugar de sobra: así `tap` puede buscar. */
    @Composable
    private fun Scrolling(content: @Composable () -> Unit) = Column(Modifier.verticalScroll(rememberScrollState())) { content() }

    /** En la flecha: en el medio de la tarjeta puede haber un botón. */
    private fun open() = compose.onAllNodesWithContentDescription("Ver", useUnmergedTree = true)[0].performScrollTo().performClick()

    private fun back() = compose.onNodeWithContentDescription("Volver").performClick()

    private fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()

    private fun waitForText(text: String) = compose.waitUntil(5_000) {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun sailing(vararg events: TripEvent, lastMs: Long = nowMs, source: DataSource = DataSource.LIVE) {
        trips.current.value = CurrentTrip(Trip(1, nowMs - 3_720_000, null, source), events.toList(), 5.34, Sample(lastMs, sogKnots = 5.0))
    }

    /** Diez minutos a motor, cinco a vela, un hueco, y cinco más a vela. */
    private fun record(id: Long = 7): TripRecord {
        val sails = Sails(Mainsail.FULL, "Génova 1")
        val startMs = nowMs - 7_200_000
        fun sample(second: Int) = Sample(
            startMs + second * 1000L, GeoPoint(-34.675 + second * 0.00001, -57.92), 5.0, 0.0, 40.0, 14.0,
        )
        return TripRecord(
            Trip(id, startMs, startMs + 1_500_000, DataSource.LIVE),
            ((0..900) + (1200..1500)).map(::sample),
            listOf(
                TripEvent.SailsChanged(startMs + 600_000, sails),
                TripEvent.EngineChanged(startMs + 600_000, null),
                TripEvent.Note(startMs + 700_000, "delfines"),
            ),
        )
    }

    @Test
    fun `sin salidas hay un solo boton`() {
        start()
        waitForText("Acá quedan tus salidas")
        compose.onAllNodesWithText("Seguir la que terminó recién").assertCountEquals(0)
        tap("Empezar salida")
        compose.waitForIdle()
        assertEquals(listOf("empezar"), trips.calls)
    }

    @Test
    fun `navegando tambien se empieza con un toque`() {
        startControls(roomy = false)
        waitForText("Empezar salida")
        tap("Empezar salida")
        compose.waitForIdle()
        assertEquals(listOf("empezar"), trips.calls)
    }

    @Test
    fun `navegando, cada cosa se marca con un toque`() {
        sailing(TripEvent.SailsChanged(0, Sails(Mainsail.FULL)), TripEvent.EngineChanged(0, null))
        startControls()
        waitForText("En salida · 1 h 02 min · 5,3 mn")
        compose.onNodeWithText("Mayor").assertIsSelected()
        compose.onNodeWithText("A vela").assertIsSelected()
        tap("Mayor") // ya está
        tap("A vela")
        tap("1 rizo")
        tap("Génova 2")
        tap("Sin proa")
        tap("A motor")
        tap("Fuera de borda")
        tap("Terminar")
        compose.waitForIdle()
        assertEquals(listOf("1 rizo", "Mayor y Génova 2", "motor", "fuera de borda", "terminar"), trips.calls)
        compose.onAllNodesWithText("Sin grabar", substring = true).assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "w1000dp-h700dp")
    fun `en la tablet acostada entra todo en una fila`() {
        sailing(TripEvent.EngineChanged(0, null))
        startControls()
        waitForText("En salida")
        listOf("A motor", "1 rizo", "Spinnaker", "Anotar").forEach { tap(it) }
        compose.waitForIdle()
        assertEquals(listOf("motor", "1 rizo", "Spinnaker"), trips.calls)
        compose.onNode(hasSetTextAction()).assertIsDisplayed()
    }

    @Test
    fun `las velas son las de los ajustes, y la que va izada no desaparece`() {
        settings.settings.value = settings.settings.value.copy(headsails = listOf("Tormentín"))
        sailing(TripEvent.SailsChanged(0, Sails(headsail = "Génova 1")))
        startControls()
        waitForText("Tormentín")
        compose.onNodeWithText("Génova 1").assertIsSelected()
        compose.onAllNodesWithText("Spinnaker").assertCountEquals(0)
        compose.onNodeWithText("A motor").assertIsSelected()
        tap("A vela")
        compose.waitForIdle()
        assertEquals(listOf("sin motor"), trips.calls)
    }

    @Test
    fun `anota, y si no llegan datos lo dice`() {
        sailing(lastMs = nowMs - 125_000, source = DataSource.SIMULATOR)
        startControls()
        waitForText("Hace 2 min que no llegan datos")
        compose.onNodeWithText("Sin grabar").assertIsDisplayed()
        compose.onNodeWithText("Salida simulada", substring = true).assertIsDisplayed()
        tap("Anotar")
        compose.onNodeWithText("Guardar").assertIsNotEnabled()
        compose.onNodeWithText("Cancelar").performClick()
        tap("Anotar")
        compose.onNode(hasSetTextAction()).performTextReplacement(" delfines ")
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        assertEquals(listOf("nota delfines"), trips.calls)
        compose.onNodeWithText("Anotar").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun `en el telefono el motor esta a un toque, y las velas en una hoja que se abre con otro`() {
        sailing(TripEvent.SailsChanged(0, Sails(Mainsail.FULL, "Génova 1")), TripEvent.EngineChanged(0, null), source = DataSource.SIMULATOR)
        startControls(roomy = false)
        waitForText("Mayor y Génova 1")
        compose.onNodeWithText("1 h 02 min · 5,3 mn", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("A vela").assertIsSelected()
        compose.onAllNodesWithText("1 rizo").assertCountEquals(0)
        tap("A motor")
        compose.onNodeWithContentDescription("Cambiar las velas").performClick()
        waitForText("Velas")
        compose.onNodeWithText("Salida simulada", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Mayor").assertIsSelected()
        tap("2 rizos")
        tap("Spinnaker")
        tap("Anotar")
        compose.onNode(hasSetTextAction()).performTextReplacement("rizo")
        compose.onNodeWithText("Guardar").performClick()
        compose.onNodeWithContentDescription("Cerrar las velas").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("2 rizos").assertCountEquals(0)
        assertEquals(listOf("motor", "2 rizos y Génova 1", "Mayor y Spinnaker", "nota rizo"), trips.calls)

        compose.onNodeWithContentDescription("Cambiar las velas").performClick()
        waitForText("Terminar salida")
        tap("Terminar salida")
        compose.waitForIdle()
        assertEquals("terminar", trips.calls.last())
        compose.onAllNodesWithText("Terminar salida").assertCountEquals(0)
    }

    @Test
    fun `sin velas lo dice`() {
        sailing()
        startControls(roomy = false)
        waitForText("Sin velas")
        compose.onNodeWithText("A motor").assertIsSelected()
    }

    @Test
    fun `la sugerencia se contesta con un toque, este donde este`() {
        val asked = mutableListOf<Any>()
        var navigating by mutableStateOf(false)
        val actions = TripsActions(accept = asked::add, reject = { asked += "no $it" })
        compose.setContent {
            KailuaTheme(night = false) {
                if (navigating) Scrolling { TripControls(TripsState(), TripAdvice.STARTED, roomy = false, actions) } else TripsScreen(TripsState(), TripAdvice.START, actions)
            }
        }
        compose.onNodeWithText("Parece que saliste. ¿Empezamos la salida?").assertIsDisplayed()
        tap("Empezar")
        tap("No")
        navigating = true
        compose.onNodeWithText("Saliste de la amarra: la salida empezó sola.").assertIsDisplayed()
        compose.onAllNodesWithText("Empezar salida").assertCountEquals(0)
        tap("Bien")
        tap("Descartarla")
        assertEquals(listOf(TripAdvice.START, "no START", TripAdvice.STARTED, "no STARTED"), asked)
    }

    @Test
    fun `si parece que va con motor, dice con cual`() {
        val asked = mutableListOf<Any>()
        val actions = TripsActions(accept = asked::add, acceptOther = { asked += "otro $it" }, reject = { asked += "no $it" })
        compose.setContent { TripControls(TripsState(), TripAdvice.ENGINE, roomy = false, actions) }
        listOf("El interno", "Fuera de borda", "No").forEach { compose.onNodeWithText(it).performClick() }
        assertEquals(listOf(TripAdvice.ENGINE, "otro ENGINE", "no ENGINE"), asked)
    }

    /** Las velas siguen marcadas, y el detalle lo cuenta aparte de la vela. */
    @Test
    @Config(qualifiers = "w420dp-h900dp")
    fun `vela y fuera de borda`() {
        sailing(TripEvent.SailsChanged(0, Sails(Mainsail.FULL)), TripEvent.EngineChanged(0, Engine.OUTBOARD))
        val startMs = trips.current.value!!.trip.startedMs
        trips.records[1] = TripRecord(
            trips.current.value!!.trip,
            List(1201) { Sample(startMs + it * 1_000L, sogKnots = 5.0) },
            listOf(TripEvent.EngineChanged(startMs, Engine.OUTBOARD), TripEvent.SailsChanged(startMs + 300_000, Sails(Mainsail.FULL))),
        )
        start()
        waitForText("Fuera de borda")
        compose.onNodeWithText("Fuera de borda").assertIsSelected()
        compose.onNodeWithText("Mayor", useUnmergedTree = true).assertExists()
        open()
        waitForText("Vela + fuera de borda")
        compose.onNode(hasText("Vela + fuera de borda") and hasText("15 min")).assertExists()
        compose.onNode(hasText("Fuera de borda") and hasText("5 min")).assertExists()
        compose.onNodeWithText("Fuera de borda encendido", substring = true).assertExists()
    }

    @Test
    fun `la que termino recien se puede seguir, y una vieja no`() {
        trips.finished.value = listOf(TripSummary(Trip(2, nowMs - 600_000, nowMs - 60_000, DataSource.LIVE), miles = 1.2, sailingMs = 300_000))
        start()
        waitForText("1,2 mn")
        compose.onNode(hasText("Duración") and hasText("9 min")).assertExists()
        compose.onNode(hasText("A vela") and hasText("5 min")).assertExists()
        compose.onAllNodesWithText("SIMULADA").assertCountEquals(0)
        tap("Seguir la que terminó recién")
        compose.waitForIdle()
        assertEquals(listOf("seguir"), trips.calls)
        trips.finished.value = listOf(TripSummary(Trip(2, 0, 45_000, DataSource.SIMULATOR)))
        waitForText("SIMULADA")
        compose.onNode(hasText("Duración") and hasText("45 s")).assertExists()
        compose.onAllNodesWithText("Seguir la que terminó recién").assertCountEquals(0)
    }

    @Test
    fun `navegando tambien se puede seguir la que termino recien`() {
        trips.finished.value = listOf(TripSummary(Trip(2, nowMs - 600_000, nowMs - 60_000, DataSource.LIVE)))
        startControls()
        waitForText("Seguir la que terminó recién")
        tap("Seguir la que terminó recién")
        compose.waitForIdle()
        assertEquals(listOf("seguir"), trips.calls)
    }

    @Test
    fun `el detalle de una salida`() {
        val record = record()
        trips.records[7] = record
        trips.finished.value = listOf(TripSummary(record.trip, miles = 2.0))
        start()
        waitForText("2,0 mn")
        open()
        waitForText("Lo que pasó")
        compose.onNodeWithText("Sin datos del AIS en esta salida.").assertExists()
        compose.onNodeWithContentDescription("Traza, el norte arriba").assertIsDisplayed()
        listOf("A motor" to "10 min", "A vela" to "10 min", "Sin datos" to "5 min", "Duración" to "25 min").forEach { (label, value) ->
            compose.onNode(hasText(label) and hasText(value)).assertExists()
        }
        compose.onNodeWithText("Viento real").assertExists()
        assertEquals("en las velas y en lo que pasó", 2, compose.onAllNodesWithText("Mayor y Génova 1").fetchSemanticsNodes().size)
        compose.onNodeWithText("«delfines»", substring = true).assertExists()
        compose.onNodeWithText("Motor apagado", substring = true).assertExists()
        assertEquals(2, compose.onAllNodesWithText("a 58° estribor", substring = true).fetchSemanticsNodes().size)

        tap("Traza GPX")
        compose.waitForIdle()
        @Suppress("DEPRECATION")
        val send = shadowOf(compose.activity).nextStartedActivity.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals("application/gpx+xml", send.type)
        @Suppress("DEPRECATION")
        assertEquals("content://salidas/7.GPX", send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM).toString())
        waitForText("Guardado en Descargas: 7.GPX")
        trips.fails = true
        tap("Tramos CSV")
        waitForText("No se pudo armar el archivo")
        trips.fails = false
        tap("Muestras CSV")
        compose.waitForIdle()
        compose.onAllNodesWithText("No se pudo", substring = true).assertCountEquals(0)

        tap("Borrar la salida")
        compose.onNodeWithText("Cancelar").performClick()
        back()
        waitForText("Empezar salida")
        // Toda la tarjeta abre la salida, no solo la flecha.
        compose.onNodeWithText("Distancia", useUnmergedTree = true).performTouchInput { click() }
        waitForText("Borrar la salida")
        tap("Borrar la salida")
        compose.onNodeWithText("Borrarla").performClick()
        compose.waitForIdle()
        assertEquals(listOf("borrar 7"), trips.calls)
        waitForText("Empezar salida")
    }

    @Test
    fun `el detalle dice como anduvo el AIS`() {
        fun sailed(id: Long, sentAt: Set<Int>) {
            val record = record(id)
            trips.records[id] = record.copy(
                samples = List(601) {
                    Sample(record.trip.startedMs + it * 1_000L, aisHeard = 4, aisSent = GeoPoint(-34.6, -57.9).takeIf { _ -> it in sentAt })
                },
            )
            trips.finished.value = listOf(TripSummary(record.trip, miles = 2.0))
        }
        sailed(7, sentAt = setOf(60, 360))
        start()
        waitForText("2,0 mn")
        open()
        waitForText("Emisiones propias")
        compose.onNode(hasText("Barcos a la vez") and hasText("hasta 4")).assertExists()
        compose.onNode(hasText("Emisiones propias") and hasText("2")).assertExists()
        compose.onNode(hasText("Última emisión")).assertExists()
        compose.onNode(hasText("Más tiempo sin emitir") and hasText("5 min, desde las", substring = true)).assertExists()
        back()
        sailed(8, sentAt = emptySet())
        waitForText("Distancia")
        open()
        waitForText("No emitió, o el multiplexor no pasa las emisiones propias.")
        compose.onAllNodesWithText("Última emisión").assertCountEquals(0)
    }

    @Test
    fun `desde la lista se exporta y se borra cada salida, sin entrar`() {
        trips.finished.value = listOf(7L, 8L).map { TripSummary(Trip(it, nowMs - 7_200_000, nowMs - 3_600_000, DataSource.LIVE)) }
        start()
        waitForText("Distancia")
        compose.onAllNodesWithText("GPX")[1].performClick()
        waitForText("Guardado en Descargas: 8.GPX")
        assertEquals(Intent.ACTION_CHOOSER, shadowOf(compose.activity).nextStartedActivity.action)
        assertNull("una sola vez", shadowOf(compose.activity).nextStartedActivity)
        compose.onAllNodesWithText("Borrar")[0].performClick()
        compose.onNodeWithText("Cancelar").performClick()
        assertEquals(0, trips.calls.size)
        compose.onAllNodesWithText("Borrar")[0].performClick()
        compose.onNodeWithText("Borrarla").performClick()
        compose.waitForIdle()
        assertEquals(listOf("borrar 7"), trips.calls)
        compose.onAllNodesWithText("¿Borrar esta salida?").assertCountEquals(0)
    }

    @Test
    fun `la que esta en curso se termina, se mira, se exporta y se borra`() {
        sailing(lastMs = nowMs - 125_000, source = DataSource.SIMULATOR)
        trips.records[1] = record(1).let { it.copy(trip = it.trip.copy(endedMs = null)) }
        start()
        waitForText("En curso")
        compose.onNode(hasText("Duración") and hasText("1 h 02")).assertExists()
        compose.onNode(hasText("Distancia") and hasText("5,3 mn")).assertExists()
        // También desde acá se marca: con la pantalla dividida, en los instrumentos no entra.
        compose.onNodeWithText("A motor").assertIsSelected()
        tap("A vela")
        compose.onNodeWithContentDescription("Cambiar las velas").performClick()
        waitForText("Velas")
        tap("Mayor")
        compose.onNodeWithContentDescription("Cerrar las velas").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("SIMULADA").assertIsDisplayed()
        compose.onNodeWithText("Hace 2 min que no llegan datos", substring = true).assertIsDisplayed()
        compose.onAllNodesWithText("Empezar salida").assertCountEquals(0)
        tap("GPX")
        waitForText("Guardado en Descargas: 1.GPX")
        open()
        waitForText("Lo que pasó")
        compose.onNode(hasText("Duración") and hasText("25 min")).assertExists()
        compose.onAllNodesWithText("Corregir las velas").assertCountEquals(0) // todavía se cambian navegando
        back()
        waitForText("Terminar salida")
        tap("Terminar salida")
        tap("Borrar")
        compose.onNodeWithText("Borrarla").performClick()
        compose.waitForIdle()
        assertEquals(listOf("sin motor", "Mayor", "terminar", "borrar 1"), trips.calls)
    }

    @Test
    fun `las velas de una salida vieja se corrigen desde el detalle`() {
        trips.records[7] = record()
        trips.finished.value = listOf(TripSummary(record().trip))
        start()
        waitForText("Distancia")
        open()
        waitForText("Corregir las velas")
        tap("Corregir las velas")
        compose.onNodeWithText("Mayor").assertIsSelected()
        tap("Cancelar")
        tap("Corregir las velas")
        tap("Génova 2")
        compose.onNodeWithText("Quedan para toda la salida.").assertExists()
        tap("Guardar velas")
        waitForText("Mayor y Génova 2")
        assertEquals(listOf("corregir 7: Mayor y Génova 2"), trips.calls)

        val twice = listOf(TripEvent.SailsChanged(1, Sails(Mainsail.FULL)), TripEvent.SailsChanged(2, Sails(Mainsail.REEF_1)))
        trips.records[7] = record().copy(events = twice)
        back()
        waitForText("Distancia")
        open()
        waitForText("Mayor, después 1 rizo")
        tap("Corregir las velas")
        compose.onNodeWithText("en lugar de los 2 cambios marcados", substring = true).assertExists()
    }

    @Test
    fun `una salida sin datos no rompe, y atras vuelve`() {
        val empty = TripRecord(Trip(3, 0, 1000, DataSource.SIMULATOR), emptyList(), listOf(TripEvent.EngineChanged(0, Engine.INBOARD)))
        trips.records[3] = empty
        trips.finished.value = listOf(TripSummary(empty.trip))
        start()
        waitForText("SIMULADA")
        compose.onNodeWithText("SIMULADA", substring = true).performClick()
        waitForText("Sin posiciones: no hay traza.")
        compose.onNodeWithText("SIMULADA: no cuenta para tu barco.").assertExists()
        compose.onNodeWithText("Ninguno: hace falta", substring = true).assertExists()
        compose.onNodeWithText("Motor encendido", substring = true).assertExists()
        compose.onAllNodesWithText("Sin datos").assertCountEquals(0)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        waitForText("Empezar salida")
    }

    @Test
    @Config(qualifiers = "w1100dp-h800dp")
    fun `en la tablet la lista queda a la vista y la salida se abre al lado`() {
        val record = record()
        trips.records[7] = record
        trips.finished.value = listOf(TripSummary(record.trip, miles = 2.0))
        start()
        waitForText("Tocá una salida para ver su traza y sus números.")
        open()
        waitForText("Lo que pasó")
        compose.onNodeWithText("Empezar salida").assertIsDisplayed()
        compose.onNodeWithContentDescription("Ver").assertIsSelected()
        compose.onAllNodesWithContentDescription("Volver").assertCountEquals(0) // no hay adónde: la lista sigue ahí
        compose.onNode(hasText("A motor") and hasText("10 min")).assertExists()
        tap("Borrar la salida")
        compose.onNodeWithText("Borrarla").performClick()
        compose.waitForIdle()
        assertEquals(listOf("borrar 7"), trips.calls)
        waitForText("Tocá una salida")
    }

    @Test
    fun `aceptar una sugerencia llega a la salida`() {
        val viewModel = TripsViewModel(boat, settings, trips, guide)
        viewModel.accept(TripAdvice.ENGINE)
        viewModel.acceptOther(TripAdvice.ENGINE)
        viewModel.accept(TripAdvice.FINISH)
        viewModel.accept(TripAdvice.START)
        viewModel.reject(TripAdvice.START)
        compose.waitForIdle()
        assertEquals(listOf("motor", "fuera de borda", "terminar", "empezar"), trips.calls)
        assertTrue(viewModel.advice.value == null)
    }
}
